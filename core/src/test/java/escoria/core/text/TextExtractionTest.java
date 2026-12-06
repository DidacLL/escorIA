package escoria.core.text;

import com.fasterxml.jackson.databind.JsonNode;
import escoria.callable.text.EvidenceRequest;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.PatternExtractionRequest;
import escoria.callable.text.TextPart;
import escoria.callable.text.TextSpan;
import escoria.core.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextExtractionTest {
    @TempDir
    Path tempDir;

    @Test
    void regexExtractsSpecExampleSurrogatePairsOptionalGroupsAndCapsOrder() {
        var op = new TextExtractRegex(TextTestSupport.noopBindings());

        // §6 example
        EvidenceResult dateResult = op.execute(new PatternExtractionRequest(
                List.of(new TextPart("note-1", "Due: 2026-12-01. Cost: EUR 50.")),
                "Due: ([0-9-]+)", 1, 4));
        assertEquals(List.of(new TextSpan("note-1", 5, 15, "2026-12-01")), dateResult.spans());

        // Surrogate pair UTF-16 indices: "A😀B" -> [1, 3)
        EvidenceResult emoji = op.execute(new PatternExtractionRequest(
                List.of(new TextPart("p1", "A😀B")), "😀", 0, 4));
        assertEquals(List.of(new TextSpan("p1", 1, 3, "😀")), emoji.spans());
        assertEquals("😀", "A😀B".substring(emoji.spans().getFirst().start(), emoji.spans().getFirst().end()));

        // Optional capture absent & zero-length captures skipped cleanly
        EvidenceResult optional = op.execute(new PatternExtractionRequest(
                List.of(new TextPart("p1", "a ab")), "(a)(b)?", 2, 5));
        assertEquals(List.of(new TextSpan("p1", 3, 4, "b")), optional.spans());

        EvidenceResult emptyMatches = op.execute(new PatternExtractionRequest(
                List.of(new TextPart("p1", "xyz")), "a*", 0, 5));
        assertTrue(emptyMatches.spans().isEmpty());

        // Multi-part identity, order, distinctness, and maxMatches cap
        EvidenceResult multi = op.execute(new PatternExtractionRequest(
                List.of(
                        new TextPart("s2", "id=10 id=20"),
                        new TextPart("s1", "id=30 id=40")),
                "id=([0-9]+)", 1, 3));
        assertEquals(List.of(
                new TextSpan("s2", 3, 5, "10"),
                new TextSpan("s2", 9, 11, "20"),
                new TextSpan("s1", 3, 5, "30")), multi.spans());

        // Lookahead duplicate capture deduplication
        EvidenceResult dedup = op.execute(new PatternExtractionRequest(
                List.of(new TextPart("p1", "ab")), "(?=(a))|(?=(a))", 1, 5));
        assertEquals(List.of(new TextSpan("p1", 0, 1, "a")), dedup.spans());

        // Half-surrogate regex match (escaped \\uD83D is valid ASCII regex) must not emit surrogate-splitting span
        EvidenceResult halfSurrogate = op.execute(new PatternExtractionRequest(
                List.of(new TextPart("p1", "A😀B")), "\\uD83D", 0, 5));
        assertTrue(halfSurrogate.spans().isEmpty());
    }

    @Test
    void regexRejectsInvalidArgumentsAndUnpairedSurrogates() {
        var op = new TextExtractRegex(TextTestSupport.noopBindings());
        var validPart = List.of(new TextPart("p1", "hello"));

        assertThrows(IllegalArgumentException.class, () -> op.execute(null));
        assertThrows(IllegalArgumentException.class,
                () -> op.execute(new PatternExtractionRequest(validPart, "[", 0, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> op.execute(new PatternExtractionRequest(validPart, "(a)", 2, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> op.execute(new PatternExtractionRequest(validPart, "(a)", -1, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> op.execute(new PatternExtractionRequest(validPart, "a", 0, 0)));
        assertThrows(IllegalArgumentException.class,
                () -> op.execute(new PatternExtractionRequest(List.of(new TextPart(" ", "a")), "a", 0, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> op.execute(new PatternExtractionRequest(
                        List.of(new TextPart("dup", "a"), new TextPart("dup", "b")), "a", 0, 2)));
        assertThrows(IllegalArgumentException.class,
                () -> op.execute(new PatternExtractionRequest(
                        List.of(new TextPart("p1", "bad\uD800")), "bad", 0, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> op.execute(new PatternExtractionRequest(validPart, "bad\uDC00", 0, 1)));
    }

    @Test
    void literalMatchesCaseFoldedUnicodeWithoutRegexMetacharacterOrAccentFolding() {
        var op = new TextExtractLiteral(TextTestSupport.noopBindings());

        // Literal "a.b" does not match "axb"
        EvidenceResult dotLiteral = op.execute(new EvidenceRequest(
                List.of(new TextPart("p1", "axb a.b A.B")), "a.b", 5));
        assertEquals(List.of(
                new TextSpan("p1", 4, 7, "a.b"),
                new TextSpan("p1", 8, 11, "A.B")), dotLiteral.spans());

        // Unicode case folding matches CAFÉ but NOT unaccented cafe
        EvidenceResult accented = op.execute(new EvidenceRequest(
                List.of(new TextPart("p1", "cafe CAFÉ Café")), "café", 5));
        assertEquals(List.of(
                new TextSpan("p1", 5, 9, "CAFÉ"),
                new TextSpan("p1", 10, 14, "Café")), accented.spans());

        // Empty sources -> empty result
        assertTrue(op.execute(new EvidenceRequest(List.of(), "abc", 2)).spans().isEmpty());

        assertThrows(IllegalArgumentException.class,
                () -> op.execute(new EvidenceRequest(List.of(new TextPart("p1", "text")), "  ", 1)));
        assertThrows(IllegalArgumentException.class,
                () -> op.execute(new EvidenceRequest(List.of(new TextPart("p1", "text")), "a", 0)));
        assertThrows(IllegalArgumentException.class,
                () -> op.execute(new EvidenceRequest(List.of(new TextPart("p1", "text")), "a\uD800", 1)));
    }

    @Test
    void qwenExtractResolvesGroundTruthQuotesCanonicalizesOrderAndSplitsOversizeSafely() throws Exception {
        AtomicReference<JsonNode> capturedPrompt = new AtomicReference<>();
        AtomicInteger callCount = new AtomicInteger();

        QwenLocalGenerator.Starter starter = TextTestSupport.mockStarter((exchange, body) -> {
            capturedPrompt.set(body);
            int call = callCount.incrementAndGet();
            if (call == 1) {
                // Return C1 before C0 to verify canonicalization back to source order
                TextTestSupport.sendStopContent(exchange,
                        "{\"matches\":[{\"candidateId\":\"C1\",\"quote\":\"Tuesday\"},{\"candidateId\":\"C0\",\"quote\":\"invoice 42\"}]}");
            } else {
                // Match inside second chunk of an oversize surrogate-containing sentence
                TextTestSupport.sendStopContent(exchange,
                        "{\"matches\":[{\"candidateId\":\"C1\",\"quote\":\"TARGET\"}]}");
            }
        });

        Settings settings = TextTestSupport.enabledQwenSettings(tempDir);
        try (QwenLocalGenerator qwen = new QwenLocalGenerator(settings, starter)) {
            var op = new TextExtractQwen(TextTestSupport.noopBindings(), qwen);

            // Empty / blank sources fast-path does NOT call Qwen
            assertTrue(op.execute(new EvidenceRequest(List.of(), "criterion", 2)).spans().isEmpty());
            assertTrue(op.execute(new EvidenceRequest(
                    List.of(new TextPart("p0", "   \n ")), "criterion", 2)).spans().isEmpty());
            assertEquals(0, callCount.get());

            // Multi-part grounded extraction + canonical ordering
            EvidenceResult result = op.execute(new EvidenceRequest(
                    List.of(
                            new TextPart("p1", "Check invoice 42 today."),
                            new TextPart("p2", "Delivery was postponed to Tuesday.")),
                    "new delivery day and invoice", 4));
            assertEquals(List.of(
                    new TextSpan("p1", 6, 16, "invoice 42"),
                    new TextSpan("p2", 26, 33, "Tuesday")), result.spans());

            JsonNode sentUser = TextTestSupport.MAPPER.readTree(
                    capturedPrompt.get().path("messages").get(1).path("content").asText());
            assertEquals("C0", sentUser.path("candidates").get(0).path("candidateId").asText());
            assertEquals("C1", sentUser.path("candidates").get(1).path("candidateId").asText());

            // Oversize >500-char sentence packed with emoji surrogate pairs
            String prefix = "😀".repeat(250); // 500 UTF-16 code units, no whitespace
            String longText = prefix + "😀 TARGET";
            EvidenceResult oversize = op.execute(new EvidenceRequest(
                    List.of(new TextPart("big", longText)), "find target", 2));
            assertEquals(1, oversize.spans().size());
            TextSpan span = oversize.spans().getFirst();
            assertEquals("TARGET", span.text());
            assertEquals("TARGET", longText.substring(span.start(), span.end()));
            assertTrue(TextValidation.isSurrogateBoundary(longText, span.start()));
            assertTrue(TextValidation.isSurrogateBoundary(longText, span.end()));
        }
    }

    @Test
    void qwenExtractRejectsHallucinationAmbiguityDuplicatesWrongIdsOverCapAndLengthStop() throws Exception {
        AtomicReference<String> mode = new AtomicReference<>("empty");
        AtomicInteger callCount = new AtomicInteger();

        QwenLocalGenerator.Starter starter = TextTestSupport.mockStarter((exchange, body) -> {
            callCount.incrementAndGet();
            switch (mode.get()) {
                case "empty" -> TextTestSupport.sendStopContent(exchange, "{\"matches\":[]}");
                case "hallucinated" -> TextTestSupport.sendStopContent(exchange,
                        "{\"matches\":[{\"candidateId\":\"C0\",\"quote\":\"Wednesday\"}]}");
                case "wrong-candidate" -> TextTestSupport.sendStopContent(exchange,
                        "{\"matches\":[{\"candidateId\":\"C0\",\"quote\":\"other sentence\"}]}");
                case "unknown-id" -> TextTestSupport.sendStopContent(exchange,
                        "{\"matches\":[{\"candidateId\":\"C99\",\"quote\":\"Tuesday\"}]}");
                case "ambiguous" -> TextTestSupport.sendStopContent(exchange,
                        "{\"matches\":[{\"candidateId\":\"C0\",\"quote\":\"day\"}]}");
                case "duplicate" -> TextTestSupport.sendStopContent(exchange,
                        "{\"matches\":[{\"candidateId\":\"C0\",\"quote\":\"Tuesday\"},{\"candidateId\":\"C0\",\"quote\":\"Tuesday\"}]}");
                case "over-cap" -> TextTestSupport.sendStopContent(exchange,
                        "{\"matches\":[{\"candidateId\":\"C0\",\"quote\":\"Tuesday\"},{\"candidateId\":\"C1\",\"quote\":\"other\"}]}");
                case "extra-field" -> TextTestSupport.sendStopContent(exchange,
                        "{\"matches\":[],\"extra\":1}");
                case "blank-quote" -> TextTestSupport.sendStopContent(exchange,
                        "{\"matches\":[{\"candidateId\":\"C0\",\"quote\":\"   \"}]}");
                case "length-stop" -> TextTestSupport.sendJson(exchange, 200,
                        "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"{\\\"matches\\\":[]}\"}}]}");
                default -> TextTestSupport.sendStopContent(exchange, "{\"matches\":[]}");
            }
        });

        Settings settings = TextTestSupport.enabledQwenSettings(tempDir);
        var req = new EvidenceRequest(
                List.of(
                        new TextPart("s1", "Tuesday day and day. Another other sentence.")),
                "delivery day", 1);

        try (QwenLocalGenerator qwen = new QwenLocalGenerator(settings, starter)) {
            var op = new TextExtractQwen(TextTestSupport.noopBindings(), qwen);

            assertTrue(op.execute(req).spans().isEmpty());

            for (String badMode : List.of(
                    "hallucinated", "wrong-candidate", "unknown-id", "ambiguous",
                    "duplicate", "over-cap", "extra-field", "blank-quote", "length-stop")) {
                mode.set(badMode);
                assertThrows(IllegalStateException.class, () -> op.execute(req),
                        "Expected rejection for mode: " + badMode);
            }
        }

        // Disabled Qwen must fail on non-empty input and NEVER fall back to literal extraction
        try (QwenLocalGenerator disabled = new QwenLocalGenerator(TextTestSupport.defaultSettings(tempDir))) {
            var op = new TextExtractQwen(TextTestSupport.noopBindings(), disabled);
            assertThrows(IllegalStateException.class, () -> op.execute(
                    new EvidenceRequest(List.of(new TextPart("s1", "Tuesday")), "Tuesday", 1)));
        }

        // Validation precedes fast-path
        try (QwenLocalGenerator disabled = new QwenLocalGenerator(TextTestSupport.defaultSettings(tempDir))) {
            var op = new TextExtractQwen(TextTestSupport.noopBindings(), disabled);
            assertThrows(IllegalArgumentException.class, () -> op.execute(
                    new EvidenceRequest(
                            List.of(new TextPart("dup", ""), new TextPart("dup", "")),
                            "criterion", 1)));
        }
        assertFalse(callCount.get() == 0);
    }

    @Test
    void qwenExtractPropagatesInterruptedException() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean interruptedPropagated = new AtomicBoolean();

        QwenLocalGenerator.Starter starter = TextTestSupport.mockStarter((exchange, body) -> {
            started.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            TextTestSupport.sendStopContent(exchange, "{\"matches\":[]}");
        });

        Settings settings = TextTestSupport.enabledQwenSettings(tempDir);
        try (QwenLocalGenerator qwen = new QwenLocalGenerator(settings, starter)) {
            var op = new TextExtractQwen(TextTestSupport.noopBindings(), qwen);
            Thread worker = new Thread(() -> {
                try {
                    op.execute(new EvidenceRequest(
                            List.of(new TextPart("s1", "Delivery Tuesday.")), "day", 1));
                } catch (InterruptedException e) {
                    interruptedPropagated.set(true);
                }
            });
            worker.start();
            assertTrue(started.await(5, TimeUnit.SECONDS));
            worker.interrupt();
            worker.join(5000);
            release.countDown();
            assertTrue(interruptedPropagated.get());
        }
    }
}
