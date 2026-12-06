package escoria.core.semantic;

import com.fasterxml.jackson.databind.JsonNode;
import escoria.callable.OperationCall;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.TextCandidate;
import escoria.core.Operations;
import escoria.core.Settings;
import escoria.core.text.QwenLocalGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static escoria.core.semantic.SemanticTestSupport.MAPPER;
import static escoria.core.semantic.SemanticTestSupport.sendJson;
import static escoria.core.semantic.SemanticTestSupport.startMockServer;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** T7: Deterministic offline HTTP-mocked tests for choose.criterion.qwen and judge.support.qwen. */
class QwenSemanticOpsTest {
    @TempDir
    Path tempDir;

    @Test
    void chooseCriterionRenumbersHandlesLiteralNoneIdSkipsEmptyAndValidatesOutputs() throws Exception {
        AtomicInteger completionCalls = new AtomicInteger();
        AtomicReference<JsonNode> lastRequest = new AtomicReference<>();
        AtomicReference<String> responseMode = new AtomicReference<>("C1");

        Settings settings = SemanticTestSupport.enabledQwenSettings(tempDir, 512, 2);
        try (QwenLocalGenerator qwen = new QwenLocalGenerator(settings, (config, apiKey) -> startMockServer(config, exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("/health".equals(path)) {
                sendJson(exchange, 200, "{\"status\":\"ok\"}");
            } else if ("/apply-template".equals(path) || "/tokenize".equals(path)) {
                sendJson(exchange, 404, "{}");
            } else if ("/v1/chat/completions".equals(path)) {
                completionCalls.incrementAndGet();
                lastRequest.set(MAPPER.readTree(exchange.getRequestBody()));
                switch (responseMode.get()) {
                    case "C0" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"label\\\":\\\"C0\\\"}\"}}]}");
                    case "C1" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"label\\\":\\\"C1\\\"}\"}}]}");
                    case "NONE" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"label\\\":\\\"NONE\\\"}\"}}]}");
                    case "OUT_OF_SET" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"label\\\":\\\"C99\\\"}\"}}]}");
                    case "EXTRA_FIELD" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"label\\\":\\\"C0\\\",\\\"why\\\":\\\"extra\\\"}\"}}]}");
                    case "NON_TEXT" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"label\\\":1}\"}}]}");
                    case "LENGTH" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"{\\\"label\\\":\\\"C0\\\"}\"}}]}");
                    case "HTTP_500" -> sendJson(exchange, 500, "{\"error\":\"server fail\"}");
                    case "OVERFLOW" -> sendJson(exchange, 400,
                            "{\"error\":{\"type\":\"exceed_context_size_error\",\"message\":\"too long\"}}");
                    case "SLOW" -> {
                        try {
                            Thread.sleep(3000);
                        } catch (InterruptedException ignored) {
                            Thread.currentThread().interrupt();
                        }
                        sendJson(exchange, 200, "{}");
                    }
                    default -> throw new AssertionError("Unknown mode");
                }
            }
        }))) {
            Operations ops = SemanticTestSupport.newOperations(tempDir, settings, ignored -> qwen);
            OperationCall<CriterionChoiceRequest, ChoiceResult> choose =
                    ops.require("choose.criterion.qwen", CriterionChoiceRequest.class, ChoiceResult.class);

            // Empty candidates returns empty without calling Qwen.
            assertEquals(new ChoiceResult(Optional.empty()),
                    choose.call(new CriterionChoiceRequest("Pick one", List.of())));
            assertEquals(0, completionCalls.get());

            List<TextCandidate> candidates = List.of(
                    new TextCandidate("trip-42", "11:00 departure", List.of("secret-alias-1")),
                    new TextCandidate("trip-17", "08:00 departure", List.of("secret-alias-2")));

            assertEquals(new ChoiceResult(Optional.of("trip-17")),
                    choose.call(new CriterionChoiceRequest("Before 09:00", candidates)));
            assertEquals(1, completionCalls.get());

            // Verify schema & prompt redaction (original IDs and aliases are never sent to Qwen).
            JsonNode sent = lastRequest.get();
            assertFalse(sent.path("chat_template_kwargs").path("enable_thinking").asBoolean(true));
            assertEquals(0, sent.path("temperature").asInt(-1));
            JsonNode schema = sent.path("response_format").path("json_schema").path("schema");
            assertFalse(schema.path("additionalProperties").asBoolean(true));
            assertEquals(List.of("C0", "C1", "NONE"),
                    java.util.stream.StreamSupport.stream(
                            schema.path("properties").path("label").path("enum").spliterator(), false)
                            .map(JsonNode::asText).toList());
            String userContent = sent.path("messages").get(1).path("content").asText();
            assertTrue(userContent.contains("C0"));
            assertTrue(userContent.contains("C1"));
            assertFalse(userContent.contains("trip-42"));
            assertFalse(userContent.contains("trip-17"));
            assertFalse(userContent.contains("secret-alias-1"));

            // Candidate ID literally equal to "NONE" maps back accurately vs model returning NONE.
            responseMode.set("C0");
            List<TextCandidate> literalNoneId = List.of(
                    new TextCandidate("NONE", "Option A", List.of()),
                    new TextCandidate("other", "Option B", List.of()));
            assertEquals(new ChoiceResult(Optional.of("NONE")),
                    choose.call(new CriterionChoiceRequest("Pick A", literalNoneId)));

            responseMode.set("NONE");
            assertEquals(new ChoiceResult(Optional.empty()),
                    choose.call(new CriterionChoiceRequest("Pick A", literalNoneId)));

            // Candidate validation runs before model call (including blank aliases).
            assertThrows(IllegalArgumentException.class, () -> choose.call(
                    new CriterionChoiceRequest("   ", candidates)));
            assertThrows(IllegalArgumentException.class, () -> choose.call(
                    new CriterionChoiceRequest("c", List.of(
                            new TextCandidate("dup", "A", List.of()),
                            new TextCandidate("dup", "B", List.of())))));
            assertThrows(IllegalArgumentException.class, () -> choose.call(
                    new CriterionChoiceRequest("c", List.of(
                            new TextCandidate("id", "A", List.of(" "))))));

            // Error paths from Qwen
            for (String badMode : List.of("OUT_OF_SET", "EXTRA_FIELD", "NON_TEXT", "LENGTH", "HTTP_500", "SLOW")) {
                responseMode.set(badMode);
                assertThrows(IllegalStateException.class, () ->
                        choose.call(new CriterionChoiceRequest("Pick", candidates)),
                        "Expected IllegalStateException for mode " + badMode);
            }
            responseMode.set("OVERFLOW");
            assertThrows(IllegalArgumentException.class, () ->
                    choose.call(new CriterionChoiceRequest("Pick", candidates)));
        }
    }

    @Test
    void judgeSupportValidatesOutputsHandlesBlankEvidenceAndPropagatesInterrupts() throws Exception {
        AtomicInteger completionCalls = new AtomicInteger();
        AtomicReference<String> responseMode = new AtomicReference<>("SUPPORTED");
        CountDownLatch startedSlow = new CountDownLatch(1);

        Settings settings = SemanticTestSupport.enabledQwenSettings(tempDir, 512, 5);
        try (QwenLocalGenerator qwen = new QwenLocalGenerator(settings, (config, apiKey) -> startMockServer(config, exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("/health".equals(path)) {
                sendJson(exchange, 200, "{\"status\":\"ok\"}");
            } else if ("/apply-template".equals(path) || "/tokenize".equals(path)) {
                sendJson(exchange, 404, "{}");
            } else if ("/v1/chat/completions".equals(path)) {
                completionCalls.incrementAndGet();
                switch (responseMode.get()) {
                    case "SUPPORTED" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"label\\\":\\\"SUPPORTED\\\"}\"}}]}");
                    case "CONTRADICTED" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"label\\\":\\\"CONTRADICTED\\\"}\"}}]}");
                    case "UNDETERMINED" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"label\\\":\\\"UNDETERMINED\\\"}\"}}]}");
                    case "BAD_LABEL" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"label\\\":\\\"MAYBE\\\"}\"}}]}");
                    case "EXTRA_FIELD" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"label\\\":\\\"SUPPORTED\\\",\\\"x\\\":1}\"}}]}");
                    case "LENGTH" -> sendJson(exchange, 200,
                            "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"{\\\"label\\\":\\\"SUPPORTED\\\"}\"}}]}");
                    case "BLOCK_FOR_INTERRUPT" -> {
                        startedSlow.countDown();
                        try {
                            Thread.sleep(5000);
                        } catch (InterruptedException ignored) {
                            Thread.currentThread().interrupt();
                        }
                        sendJson(exchange, 200, "{}");
                    }
                    default -> throw new AssertionError("Unknown mode");
                }
            }
        }))) {
            Operations ops = SemanticTestSupport.newOperations(tempDir, settings, ignored -> qwen);
            OperationCall<EvidenceClaim, EvidenceVerdict> judge =
                    ops.require("judge.support.qwen", EvidenceClaim.class, EvidenceVerdict.class);

            // Blank evidence -> UNDETERMINED without calling Qwen.
            assertEquals(EvidenceVerdict.UNDETERMINED, judge.call(new EvidenceClaim("   ", "Claim")));
            assertEquals(0, completionCalls.get());

            // Blank claim rejected even when evidence is blank.
            assertThrows(IllegalArgumentException.class, () -> judge.call(new EvidenceClaim("", "  ")));

            assertEquals(EvidenceVerdict.SUPPORTED, judge.call(new EvidenceClaim("Evidence", "Claim")));
            responseMode.set("CONTRADICTED");
            assertEquals(EvidenceVerdict.CONTRADICTED, judge.call(new EvidenceClaim("Evidence", "Claim")));
            responseMode.set("UNDETERMINED");
            assertEquals(EvidenceVerdict.UNDETERMINED, judge.call(new EvidenceClaim("Evidence", "Claim")));

            for (String badMode : List.of("BAD_LABEL", "EXTRA_FIELD", "LENGTH")) {
                responseMode.set(badMode);
                assertThrows(IllegalStateException.class, () -> judge.call(new EvidenceClaim("Evidence", "Claim")));
            }

            // InterruptedException propagates cleanly without returning UNDETERMINED.
            responseMode.set("BLOCK_FOR_INTERRUPT");
            AtomicReference<Throwable> thrown = new AtomicReference<>();
            Thread worker = new Thread(() -> {
                try {
                    judge.call(new EvidenceClaim("Evidence", "Claim"));
                } catch (Throwable t) {
                    thrown.set(t);
                }
            });
            worker.start();
            assertTrue(startedSlow.await(5, TimeUnit.SECONDS));
            worker.interrupt();
            worker.join(5000);
            assertTrue(thrown.get() instanceof InterruptedException,
                    "Expected InterruptedException propagation, got: " + thrown.get());
        }
    }
}
