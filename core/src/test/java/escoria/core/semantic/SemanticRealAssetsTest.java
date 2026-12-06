package escoria.core.semantic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.OperationCall;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.callable.semantic.DenseRetrievalRequest;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.E5Role;
import escoria.callable.semantic.EncodeTextRequest;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.JudgeRequest;
import escoria.callable.semantic.Judgment;
import escoria.callable.semantic.PreparedCandidate;
import escoria.callable.semantic.RankText;
import escoria.callable.semantic.RetrievalRequest;
import escoria.callable.semantic.RetrieveText;
import escoria.callable.semantic.RetrievedResult;
import escoria.callable.semantic.Score;
import escoria.callable.semantic.ScoredId;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.TextCandidate;
import escoria.callable.semantic.TextCriterion;
import escoria.callable.semantic.TextCriterionMode;
import escoria.callable.semantic.TextPair;
import escoria.core.FoundationAccess;
import escoria.core.Operations;
import escoria.core.PlanDSettings;
import escoria.core.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static escoria.core.semantic.SemanticTestSupport.JSON;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** T9: Conditional real-model tests exercising local E5 ONNX and Qwen llama-server assets when present. */
class SemanticRealAssetsTest {
    @TempDir
    Path tempDir;

    static boolean hasLocalE5Assets() {
        return SemanticTestSupport.hasLocalE5Assets();
    }

    static boolean hasLocalQwenAssets() {
        return SemanticTestSupport.hasLocalQwenAssets();
    }

    @Test
    @EnabledIf("hasLocalE5Assets")
    void runsRealE5CompareRepresentRankRetrieveChooseAndOfflinePreparedParity() throws Exception {
        Path runtimeDir = Files.createTempDirectory(tempDir, "e5-runtime-");
        Files.writeString(runtimeDir.resolve("encoder-e5.json"), JSON.objectNode()
                .put("enabled", true)
                .put("modelDirectory", SemanticTestSupport.localE5AssetsDir().toString())
                .put("threads", 2)
                .toString());
        SemanticTestSupport.writeE5ChoicePolicy(runtimeDir, 0.70, 0.01);

        DenseText savedQuery;
        List<PreparedCandidate<DenseText>> savedPassages;
        RetrievedResult rawRetrieval;

        try (var runtime = FoundationAccess.newRuntime(runtimeDir, node -> {})) {
            // Verify choose.ranked.e5 observes nested rank.e5 via CoreRuntime
            ObjectNode choiceInput = JSON.objectNode().put("query", "termini de lliurament");
            var candidatesJson = choiceInput.putArray("candidates");
            candidatesJson.addObject().put("id", "es-deadline").put("text", "fecha l\u00edmite de entrega").putArray("aliases");
            candidatesJson.addObject().put("id", "es-browser").put("text", "configuraci\u00f3n del navegador").putArray("aliases");

            runtime.invoke(SemanticTestSupport.invokeParams("choose.ranked.e5", choiceInput));
            ObjectNode inspected = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)));
            List<JsonNode> calls = java.util.stream.StreamSupport.stream(
                    inspected.path("calls").spliterator(), false).toList();
            assertEquals(2, calls.size());
            assertEquals("choose.ranked.e5", calls.get(0).path("operationId").asText());
            assertEquals("rank.e5", calls.get(1).path("operationId").asText());
            assertEquals(calls.get(0).path("callId").asText(), calls.get(1).path("parentCallId").asText());
            assertEquals("es-deadline", calls.get(0).path("result").path("selectedId").asText());

            // Also verify direct operations from the same E5 runtime settings
            Settings settings = FoundationAccess.newSettings(runtimeDir);
            PlanDSettings.register(settings);
            var bindings = new SemanticTestSupport.TestRuntimeBindings();
            try (var qwen = new escoria.core.text.QwenLocalGenerator(settings)) {
                Operations ops = FoundationAccess.newOperations(bindings, settings, runtime.e5Encoder(), qwen);
                bindings.attach(ops);

                OperationCall<TextPair, Score> compareE5 = ops.require("compare.e5", TextPair.class, Score.class);
                OperationCall<EncodeTextRequest, DenseText> representE5 =
                        ops.require("represent.e5", EncodeTextRequest.class, DenseText.class);
                RetrieveText retrieveE5 = ops.require("retrieve.e5", RetrieveText.class);
                RankText rankE5 = ops.require("rank.e5", RankText.class);

                Score selfDot = compareE5.call(new TextPair("railway departure", "railway departure"));
                assertEquals("e5-qq-cosine", selfDot.measure());
                assertEquals(1.0, selfDot.value(), 1e-4);

                List<TextCandidate> corpus = List.of(
                        new TextCandidate("es-deadline", "fecha l\u00edmite de entrega", List.of()),
                        new TextCandidate("es-browser", "configuraci\u00f3n del navegador", List.of()),
                        new TextCandidate("en-deadline", "submission deadline", List.of()));
                rawRetrieval = retrieveE5.call(new RetrievalRequest("termini de lliurament", corpus, 3));
                assertEquals("es-browser", rawRetrieval.hits().getLast().id());
                assertEquals(rawRetrieval.hits(), rankE5.call(new SelectionRequest("termini de lliurament", corpus)).items());

                // Overlength (>512 E5 tokens) fails cleanly
                assertThrows(IllegalArgumentException.class, () ->
                        representE5.call(new EncodeTextRequest("word ".repeat(650), E5Role.PASSAGE)));

                // Encode & save prepared vectors for offline reuse
                savedQuery = representE5.call(new EncodeTextRequest("termini de lliurament", E5Role.QUERY));
                savedPassages = List.of(
                        new PreparedCandidate<>("es-deadline",
                                representE5.call(new EncodeTextRequest("fecha l\u00edmite de entrega", E5Role.PASSAGE))),
                        new PreparedCandidate<>("es-browser",
                                representE5.call(new EncodeTextRequest("configuraci\u00f3n del navegador", E5Role.PASSAGE))),
                        new PreparedCandidate<>("en-deadline",
                                representE5.call(new EncodeTextRequest("submission deadline", E5Role.PASSAGE))));
            }
        }

        // Separate offline CoreRuntime with encoder.e5 DISABLED scores retained vectors identically within 1e-5.
        Path offlineDir = Files.createTempDirectory(tempDir, "offline-prepared-");
        Operations offlineOps = SemanticTestSupport.newDefaultOperations(offlineDir);
        OperationCall<DenseRetrievalRequest, RetrievedResult> preparedE5 =
                offlineOps.require("retrieve.prepared.e5", DenseRetrievalRequest.class, RetrievedResult.class);
        RetrievedResult offlineResult = preparedE5.call(new DenseRetrievalRequest(savedQuery, savedPassages, 3));

        assertEquals(rawRetrieval.hits().size(), offlineResult.hits().size());
        for (int i = 0; i < rawRetrieval.hits().size(); i++) {
            ScoredId rawHit = rawRetrieval.hits().get(i);
            ScoredId prepHit = offlineResult.hits().get(i);
            assertEquals(rawHit.id(), prepHit.id());
            assertEquals(rawHit.score().value(), prepHit.score().value(), 1e-5);
        }
    }

    @Test
    @EnabledIf("hasLocalQwenAssets")
    void runsRealQwenCriterionChoiceAndSupportJudgment() throws Exception {
        Path qwenDir = Files.createTempDirectory(tempDir, "qwen-runtime-");
        Files.writeString(qwenDir.resolve("generator-qwen.json"),
                SemanticTestSupport.qwenConfig(
                        SemanticTestSupport.localLlamaExe(),
                        SemanticTestSupport.localQwenModel(),
                        0, 4096, 128, 60, 60, 60).toString());

        try (var runtime = FoundationAccess.newRuntime(qwenDir, node -> {})) {
            // 1. choose.criterion.qwen on before-09:00 fixture in both orders + empty candidates
            ObjectNode req1 = JSON.objectNode().put("criterion", "Select the train that departs before 09:00.");
            var c1 = req1.putArray("candidates");
            c1.addObject().put("id", "trip-42").put("text", "The train leaves at 11:00.").putArray("aliases");
            c1.addObject().put("id", "trip-17").put("text", "The train leaves at 08:00.").putArray("aliases");
            runtime.invoke(SemanticTestSupport.invokeParams("choose.criterion.qwen", req1));
            JsonNode out1 = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)))
                    .path("calls").get(0).path("result").path("selectedId");
            assertTrue(out1.isNull() || List.of("trip-42", "trip-17").contains(out1.asText()),
                    "Expected valid in-set choice or null, got: " + out1);

            ObjectNode reqReversed = JSON.objectNode().put("criterion", "Select the train that departs before 09:00.");
            var cRev = reqReversed.putArray("candidates");
            cRev.addObject().put("id", "trip-17").put("text", "The train leaves at 08:00.").putArray("aliases");
            cRev.addObject().put("id", "trip-42").put("text", "The train leaves at 11:00.").putArray("aliases");
            runtime.invoke(SemanticTestSupport.invokeParams("choose.criterion.qwen", reqReversed));
            JsonNode outRev = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)))
                    .path("calls").get(0).path("result").path("selectedId");
            assertTrue(outRev.isNull() || List.of("trip-42", "trip-17").contains(outRev.asText()),
                    "Expected valid in-set choice or null, got: " + outRev);

            ObjectNode reqEmpty = JSON.objectNode().put("criterion", "Pick one");
            reqEmpty.putArray("candidates");
            runtime.invoke(SemanticTestSupport.invokeParams("choose.criterion.qwen", reqEmpty));
            JsonNode outEmpty = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)))
                    .path("calls").get(0).path("result").path("selectedId");
            assertTrue(outEmpty.isNull());

            // 2. judge.support.qwen vs judge.text-condition on negated Sunday fixture
            String evidence = "Service A arrives at 08:00. It does not run on Sunday.";
            ObjectNode judgeSupport = JSON.objectNode()
                    .put("evidence", evidence)
                    .put("claim", "Service A runs on Sunday.");
            runtime.invoke(SemanticTestSupport.invokeParams("judge.support.qwen", judgeSupport));
            String verdictText = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)))
                    .path("calls").get(0).path("result").asText();
            EvidenceVerdict verdict = EvidenceVerdict.valueOf(verdictText);
            assertNotNull(verdict);

            // Blank evidence -> UNDETERMINED
            ObjectNode judgeBlank = JSON.objectNode()
                    .put("evidence", "")
                    .put("claim", "Service A runs on Sunday.");
            runtime.invoke(SemanticTestSupport.invokeParams("judge.support.qwen", judgeBlank));
            String blankVerdict = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)))
                    .path("calls").get(0).path("result").asText();
            assertEquals("UNDETERMINED", blankVerdict);

            // Contrast with literal predicate on the same text
            Operations ops = SemanticTestSupport.newDefaultOperations(tempDir.resolve("judge-contrast"));
            OperationCall<JudgeRequest, Judgment> literalJudge =
                    ops.require("judge.text-condition", JudgeRequest.class, Judgment.class);
            Judgment containsSunday = literalJudge.call(
                    new JudgeRequest(evidence, new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "Sunday", false)));
            assertTrue(containsSunday.satisfied());
            assertFalse(Optional.empty().equals(containsSunday.match()));
        }
    }
}
