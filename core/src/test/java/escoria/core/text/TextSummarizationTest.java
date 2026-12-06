package escoria.core.text;

import com.fasterxml.jackson.databind.JsonNode;
import escoria.callable.text.SummaryRequest;
import escoria.callable.text.SummaryResult;
import escoria.callable.text.TextPart;
import escoria.callable.text.TextSpan;
import escoria.core.FoundationAccess;
import escoria.core.PlanDSettings;
import escoria.core.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextSummarizationTest {
    @TempDir
    Path tempDir;

    @Test
    void extractiveMatchesSpecExampleNoMatchEmptyDedupAndBudgetAccounting() {
        var op = new TextSummarizeExtractive(TextTestSupport.noopBindings(), TextTestSupport.defaultSettings(tempDir));

        // §6 / §8 fixture
        SummaryResult cost = op.execute(new SummaryRequest(
                List.of(new TextPart("note-1", "Due: 2026-12-01. Cost: EUR 50.")),
                "Cost", "en", 80));
        assertEquals("Cost: EUR 50.", cost.text());
        assertEquals(List.of(new TextSpan("note-1", 17, 30, "Cost: EUR 50.")), cost.excerpts());

        // Focus with no match returns empty (never falls back to general summary)
        SummaryResult noMatch = op.execute(new SummaryRequest(
                List.of(new TextPart("note-1", "Due: 2026-12-01. Cost: EUR 50.")),
                "Warranty", "en", 80));
        assertEquals(new SummaryResult("", List.of()), noMatch);

        // Deduplication suppresses repeated normalized sentence, retains first occurrence
        SummaryResult dedup = op.execute(new SummaryRequest(
                List.of(
                        new TextPart("p1", "Cost: EUR 50. Budget updated."),
                        new TextPart("p2", "  cost: eur 50!  ")),
                "Cost", "en", 100));
        assertEquals("Cost: EUR 50.", dedup.text());
        assertEquals(List.of(new TextSpan("p1", 0, 13, "Cost: EUR 50.")), dedup.excerpts());

        // Greedy maxChars accounting including '\n' and skipping oversized higher-scored candidate
        // Sentences: "Cost urgent high alert." (len 23, score 1.0), "Cost ok." (len 8, score 0.5), "Cost is 5." (len 10, score 0.5)
        // With focus="Cost urgent", first is 23 chars (too big for maxChars=19), so skips and picks "Cost ok." (8) + "\n" + "Cost is 5." (10) = 19!
        String text = "Cost urgent high alert. Cost ok. Cost is 5.";
        SummaryResult budgeted = op.execute(new SummaryRequest(
                List.of(new TextPart("p1", text)),
                "Cost urgent", "en", 19));
        assertEquals("Cost ok.\nCost is 5.", budgeted.text());
        assertEquals(List.of(
                new TextSpan("p1", 24, 32, "Cost ok."),
                new TextSpan("p1", 33, 43, "Cost is 5.")), budgeted.excerpts());

        // Cap smaller than every candidate -> empty
        assertEquals(new SummaryResult("", List.of()), op.execute(new SummaryRequest(
                List.of(new TextPart("p1", "Short sentence.")), "", "en", 5)));
    }

    @Test
    void extractiveGeneralFocusAndOriginalOrderEmissionAndMultilingualSegmentation() {
        var op = new TextSummarizeExtractive(TextTestSupport.noopBindings(), TextTestSupport.defaultSettings(tempDir));

        // General summary: corpus frequency mean & emission in original order
        // Tokens: "alpha beta." -> {alpha, beta}; "gamma delta." -> {gamma, delta}; "alpha gamma." -> {alpha, gamma}
        // Counts: alpha=2, beta=1, gamma=2, delta=1
        // Means: s0=(2+1)/2=1.5, s1=(2+1)/2=1.5, s2=(2+2)/2=2.0
        // With maxChars=24: picks s2 (12 chars) then tie between s0 and s1 picks earlier s0 (11 chars): 12+1+11=24!
        // Emitted in original order: s0 then s2!
        String corpus = "Alpha beta. Gamma delta. Alpha gamma.";
        SummaryResult general = op.execute(new SummaryRequest(
                List.of(new TextPart("c1", corpus)), "", "en", 24));
        assertEquals("Alpha beta.\nAlpha gamma.", general.text());
        assertEquals(List.of(
                new TextSpan("c1", 0, 11, "Alpha beta."),
                new TextSpan("c1", 25, 37, "Alpha gamma.")), general.excerpts());

        // Punctuation-only focus uses general scoring
        SummaryResult punctFocus = op.execute(new SummaryRequest(
                List.of(new TextPart("c1", corpus)), "---", "en", 24));
        assertEquals(general, punctFocus);

        // Multilingual Spanish & Catalan segmentation, accents, multiline whitespace, exact span offsets
        String esText = "  ¿Cuándo llega el tren? \n El coste es 50 €.  ";
        SummaryResult es = op.execute(new SummaryRequest(
                List.of(new TextPart("es-1", esText)), "coste", "es", 100));
        assertEquals("El coste es 50 €.", es.text());
        TextSpan esSpan = es.excerpts().getFirst();
        assertEquals(esSpan.text(), esText.substring(esSpan.start(), esSpan.end()));

        String caText = "Quan arriba el tren?  El cost és d'un milió d'euros.";
        SummaryResult ca = op.execute(new SummaryRequest(
                List.of(new TextPart("ca-1", caText)), "milió", "ca", 100));
        assertEquals("El cost és d'un milió d'euros.", ca.text());
        TextSpan caSpan = ca.excerpts().getFirst();
        assertEquals(caSpan.text(), caText.substring(caSpan.start(), caSpan.end()));
    }

    @Test
    void extractiveStopwordsHandlingFallbackAndInvalidConfigFailure() throws Exception {
        Path stopDir = Files.createTempDirectory(tempDir, "stopwords-");
        Path enStop = stopDir.resolve("en.txt");
        Files.writeString(enStop, "\uFEFF# comment\n\nthe\nis\nand\n");
        Files.writeString(stopDir.resolve("summarize-stopwords.json"),
                TextTestSupport.JSON.objectNode()
                        .set("filesByLanguage", TextTestSupport.JSON.objectNode().put("en", enStop.toString()))
                        .toString());

        Settings settings = FoundationAccess.newSettings(stopDir);
        PlanDSettings.register(settings);
        var op = new TextSummarizeExtractive(TextTestSupport.noopBindings(), settings);

        // Focus "the and" -> all focus tokens are stopwords -> falls back to unfiltered focus tokens!
        // Region tag "en-US" matches configured "en" stopwords
        SummaryResult unfilteredFallback = op.execute(new SummaryRequest(
                List.of(
                        new TextPart("s1", "First item."),
                        new TextPart("s2", "Apples and pears.")),
                "the and", "en-US", 100));
        assertEquals("Apples and pears.", unfilteredFallback.text());

        // Absent language "ca" -> no stopwords applied (both "la" and "cost" active)
        SummaryResult absentLang = op.execute(new SummaryRequest(
                List.of(new TextPart("s1", "La factura és clara.")), "la", "ca", 100));
        assertEquals("La factura és clara.", absentLang.text());

        // Deleted stopword file fails cleanly with IllegalStateException (no silent fallback)
        Files.delete(enStop);
        assertThrows(IllegalStateException.class, () -> op.execute(new SummaryRequest(
                List.of(new TextPart("s1", "The train arrived.")), "train", "en", 100)));

        // Corrupt startup summarize-stopwords.json -> NullNode effective -> IllegalStateException
        Path badDir = Files.createTempDirectory(tempDir, "bad-stopwords-");
        Files.writeString(badDir.resolve("summarize-stopwords.json"), "{\"filesByLanguage\":{\"und\":\"x\"}}");
        Settings badSettings = FoundationAccess.newSettings(badDir);
        PlanDSettings.register(badSettings);
        var badOp = new TextSummarizeExtractive(TextTestSupport.noopBindings(), badSettings);
        assertThrows(IllegalStateException.class, () -> badOp.execute(new SummaryRequest(
                List.of(new TextPart("s1", "Hello.")), "", "en", 100)));
    }

    @Test
    void extractiveRejectsInvalidArguments() {
        var op = new TextSummarizeExtractive(TextTestSupport.noopBindings(), TextTestSupport.defaultSettings(tempDir));
        var parts = List.of(new TextPart("p1", "Valid sentence."));

        assertThrows(IllegalArgumentException.class, () -> op.execute(null));
        assertThrows(IllegalArgumentException.class, () -> op.execute(new SummaryRequest(parts, "", "", 50)));
        assertThrows(IllegalArgumentException.class, () -> op.execute(new SummaryRequest(parts, "", "und", 50)));
        assertThrows(IllegalArgumentException.class, () -> op.execute(new SummaryRequest(parts, "", "en_US", 50)));
        assertThrows(IllegalArgumentException.class, () -> op.execute(new SummaryRequest(parts, "", "en", 0)));
        assertThrows(IllegalArgumentException.class, () -> op.execute(new SummaryRequest(parts, "x\uD800", "en", 50)));
        assertThrows(IllegalArgumentException.class, () -> op.execute(new SummaryRequest(
                List.of(new TextPart("dup", "a."), new TextPart("dup", "b.")), "", "en", 50)));
    }

    @Test
    void qwenSummarizeHandlesFastPathValidOutputAndStrictRejections() throws Exception {
        AtomicReference<String> mode = new AtomicReference<>("ok");
        AtomicReference<JsonNode> capturedBody = new AtomicReference<>();
        AtomicInteger calls = new AtomicInteger();

        QwenLocalGenerator.Starter starter = TextTestSupport.mockStarter((exchange, body) -> {
            calls.incrementAndGet();
            capturedBody.set(body);
            switch (mode.get()) {
                case "ok" -> TextTestSupport.sendStopContent(exchange,
                        "{\"text\":\"Do not ship 12 units before Tuesday; Anna may confirm.\"}");
                case "empty" -> TextTestSupport.sendStopContent(exchange, "{\"text\":\"\"}");
                case "whitespace" -> TextTestSupport.sendStopContent(exchange, "{\"text\":\"   \"}");
                case "overlength" -> TextTestSupport.sendStopContent(exchange,
                        "{\"text\":\"" + "a".repeat(81) + "\"}");
                case "extra-field" -> TextTestSupport.sendStopContent(exchange,
                        "{\"text\":\"ok\",\"excerpts\":[]}");
                case "length-stop" -> TextTestSupport.sendJson(exchange, 200,
                        "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"{\\\"text\\\":\\\"cut\\\"}\"}}]}");
                default -> TextTestSupport.sendStopContent(exchange, "{\"text\":\"ok\"}");
            }
        });

        Settings settings = TextTestSupport.enabledQwenSettings(tempDir);
        try (QwenLocalGenerator qwen = new QwenLocalGenerator(settings, starter)) {
            var op = new TextSummarizeQwen(TextTestSupport.noopBindings(), qwen);

            // Empty / all-blank sources fast-path does NOT call Qwen
            assertEquals(new SummaryResult("", List.of()), op.execute(
                    new SummaryRequest(List.of(), "focus", "en", 80)));
            assertEquals(new SummaryResult("", List.of()), op.execute(
                    new SummaryRequest(List.of(new TextPart("s1", "  \n ")), "focus", "en", 80)));
            assertEquals(0, calls.get());

            // Valid summary has empty excerpts
            SummaryResult res = op.execute(new SummaryRequest(
                    List.of(new TextPart("s1", "Do not ship 12 units before Tuesday. Anna may confirm later.")),
                    "shipping", "en", 80));
            assertEquals("Do not ship 12 units before Tuesday; Anna may confirm.", res.text());
            assertTrue(res.excerpts().isEmpty());

            JsonNode userPayload = TextTestSupport.MAPPER.readTree(
                    capturedBody.get().path("messages").get(1).path("content").asText());
            assertEquals(80, userPayload.path("maxChars").asInt());

            // Empty string allowed
            mode.set("empty");
            assertEquals(new SummaryResult("", List.of()), op.execute(new SummaryRequest(
                    List.of(new TextPart("s1", "Some text.")), "unrelated", "en", 80)));

            // Rejections
            for (String bad : List.of("whitespace", "overlength", "extra-field", "length-stop")) {
                mode.set(bad);
                assertThrows(IllegalStateException.class, () -> op.execute(new SummaryRequest(
                        List.of(new TextPart("s1", "Some text.")), "", "en", 80)),
                        "Expected failure for mode: " + bad);
            }
        }

        // Request validation precedes empty fast-path
        try (QwenLocalGenerator disabled = new QwenLocalGenerator(TextTestSupport.defaultSettings(tempDir))) {
            var op = new TextSummarizeQwen(TextTestSupport.noopBindings(), disabled);
            assertThrows(IllegalArgumentException.class, () -> op.execute(new SummaryRequest(
                    List.of(new TextPart("dup", ""), new TextPart("dup", "")), "", "en", 80)));
            assertThrows(IllegalArgumentException.class, () -> op.execute(new SummaryRequest(
                    List.of(), "", "und", 80)));
        }
    }
}
