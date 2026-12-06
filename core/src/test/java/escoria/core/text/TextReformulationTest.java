package escoria.core.text;

import com.fasterxml.jackson.databind.JsonNode;
import escoria.callable.text.LineForm;
import escoria.callable.text.LineFormatRequest;
import escoria.callable.text.ReformulationRequest;
import escoria.callable.text.ReformulationResult;
import escoria.core.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TextReformulationTest {
    @TempDir
    Path tempDir;

    @Test
    void lineFormatterHandlesAllModesWhitespaceBlankLinesAndUnicode() {
        var op = new TextReformulateLines(TextTestSupport.noopBindings());

        // §6 example
        assertEquals(new ReformulationResult("- Due: 2026-12-01\n- Cost: EUR 50"),
                op.execute(new LineFormatRequest("Due: 2026-12-01\nCost: EUR 50", LineForm.BULLETS)));

        // Empty / blank input
        assertEquals(new ReformulationResult(""), op.execute(new LineFormatRequest("", LineForm.BULLETS)));
        assertEquals(new ReformulationResult(""), op.execute(new LineFormatRequest("  \r\n\t\n ", LineForm.NUMBERED)));

        // CRLF/CR normalization, blank-line omission, surrounding whitespace stripping
        String messy = "  \u0020- item 1 \r\n\n\t Ángel 42  \r  line 3 ";
        assertEquals(new ReformulationResult("- - item 1\n- Ángel 42\n- line 3"),
                op.execute(new LineFormatRequest(messy, LineForm.BULLETS)));
        assertEquals(new ReformulationResult("1. - item 1\n2. Ángel 42\n3. line 3"),
                op.execute(new LineFormatRequest(messy, LineForm.NUMBERED)));
        assertEquals(new ReformulationResult("- item 1 Ángel 42 line 3"),
                op.execute(new LineFormatRequest(messy, LineForm.PARAGRAPH)));

        // Validation
        assertThrows(IllegalArgumentException.class, () -> op.execute(null));
        assertThrows(NullPointerException.class,
                () -> new LineFormatRequest("ok", null));
        assertThrows(IllegalArgumentException.class,
                () -> op.execute(new LineFormatRequest("bad\uD800", LineForm.PARAGRAPH)));
    }

    @Test
    void qwenReformulateValidatesInputsHandlesBlankFastPathAndRejectsMalformedOrOverlengthResponses()
            throws Exception {
        AtomicReference<String> mode = new AtomicReference<>("ok");
        AtomicReference<JsonNode> capturedBody = new AtomicReference<>();
        AtomicInteger calls = new AtomicInteger();

        QwenLocalGenerator.Starter starter = TextTestSupport.mockStarter((exchange, body) -> {
            calls.incrementAndGet();
            capturedBody.set(body);
            switch (mode.get()) {
                case "ok" -> TextTestSupport.sendStopContent(exchange,
                        "{\"text\":\"Could you please send the report by Tuesday?\"}");
                case "empty" -> TextTestSupport.sendStopContent(exchange, "{\"text\":\"\"}");
                case "whitespace" -> TextTestSupport.sendStopContent(exchange, "{\"text\":\"  \\n \"}");
                case "overlength" -> TextTestSupport.sendStopContent(exchange,
                        "{\"text\":\"" + "x".repeat(81) + "\"}");
                case "extra-field" -> TextTestSupport.sendStopContent(exchange,
                        "{\"text\":\"ok\",\"note\":\"extra\"}");
                case "length-stop" -> TextTestSupport.sendJson(exchange, 200,
                        "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"{\\\"text\\\":\\\"partial\\\"}\"}}]}");
                default -> TextTestSupport.sendStopContent(exchange, "{\"text\":\"ok\"}");
            }
        });

        Settings settings = TextTestSupport.enabledQwenSettings(tempDir);
        try (QwenLocalGenerator qwen = new QwenLocalGenerator(settings, starter)) {
            var op = new TextReformulateQwen(TextTestSupport.noopBindings(), qwen);

            // Blank text fast-path does NOT call Qwen
            assertEquals(new ReformulationResult(""),
                    op.execute(new ReformulationRequest("   \n ", "make polite", "en", 80)));
            assertEquals(0, calls.get());

            // Valid rewrite
            ReformulationResult res = op.execute(
                    new ReformulationRequest("Send the report by Tuesday.", "make polite", "en", 80));
            assertEquals("Could you please send the report by Tuesday?", res.text());
            assertEquals(1, calls.get());

            JsonNode userPayload = TextTestSupport.MAPPER.readTree(
                    capturedBody.get().path("messages").get(1).path("content").asText());
            assertEquals("make polite", userPayload.path("purpose").asText());
            assertEquals("en", userPayload.path("languageTag").asText());
            assertEquals(80, userPayload.path("maxChars").asInt());

            // Empty "" output is allowed
            mode.set("empty");
            assertEquals(new ReformulationResult(""),
                    op.execute(new ReformulationRequest("Something", "make polite", "en", 80)));

            // Rejections without truncation or fallback
            for (String bad : ListOf("whitespace", "overlength", "extra-field", "length-stop")) {
                mode.set(bad);
                assertThrows(IllegalStateException.class, () -> op.execute(
                        new ReformulationRequest("Send the report by Tuesday.", "make polite", "en", 80)),
                        "Expected failure for mode: " + bad);
            }
        }

        // Request validation runs BEFORE blank fast-path
        try (QwenLocalGenerator disabled = new QwenLocalGenerator(TextTestSupport.defaultSettings(tempDir))) {
            var op = new TextReformulateQwen(TextTestSupport.noopBindings(), disabled);
            assertThrows(IllegalArgumentException.class, () -> op.execute(
                    new ReformulationRequest("", "  ", "en", 80)));
            assertThrows(IllegalArgumentException.class, () -> op.execute(
                    new ReformulationRequest("", "make polite", "und", 80)));
            assertThrows(IllegalArgumentException.class, () -> op.execute(
                    new ReformulationRequest("", "make polite", "en", 0)));
            assertThrows(IllegalArgumentException.class, () -> op.execute(
                    new ReformulationRequest("bad\uDC00", "make polite", "en", 80)));
        }
    }

    private static java.util.List<String> ListOf(String... items) {
        return java.util.List.of(items);
    }
}
