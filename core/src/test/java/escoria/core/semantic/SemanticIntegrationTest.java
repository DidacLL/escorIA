package escoria.core.semantic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.core.FoundationAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static escoria.core.semantic.SemanticTestSupport.JSON;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** T8: DirectInput, ExecutionLog/ExecutionTrace nested call observation, and composition tests. */
class SemanticIntegrationTest {
    @TempDir
    Path tempDir;

    @Test
    void executesDirectJsonInvocationsObservesNestedRankCallsAndDistinguishesAbsenceFromFailure() throws Exception {
        SemanticTestSupport.writeLexicalChoicePolicy(tempDir, 0.5, 0.2);

        try (var runtime = FoundationAccess.newRuntime(tempDir, node -> {})) {
            // 1. Direct JSON invocation of judge.text-condition (satisfied + absent)
            ObjectNode judgeMatch = JSON.objectNode().put("evidence", "ABC-123");
            judgeMatch.putObject("criterion")
                    .put("mode", "MATCHES_REGEX")
                    .put("expression", "[A-Z]{3}-[0-9]{3}")
                    .put("ignoreCase", false);
            runtime.invoke(SemanticTestSupport.invokeParams("judge.text-condition", judgeMatch));
            ObjectNode inspectedMatch = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)));
            JsonNode matchResult = inspectedMatch.path("calls").get(0).path("result");
            assertTrue(matchResult.path("satisfied").asBoolean());
            assertEquals(0, matchResult.path("match").path("startInclusive").asInt());
            assertEquals(7, matchResult.path("match").path("endExclusive").asInt());

            // 2. choose.ranked.lexical falling back to observed nested rank.lexical
            ObjectNode rankedChoiceInput = JSON.objectNode().put("query", "firefox browser");
            var candidates = rankedChoiceInput.putArray("candidates");
            candidates.addObject().put("id", "app-17").put("text", "Firefox web browser").putArray("aliases");
            candidates.addObject().put("id", "app-99").put("text", "Notes").putArray("aliases");

            runtime.invoke(SemanticTestSupport.invokeParams("choose.ranked.lexical", rankedChoiceInput));
            ObjectNode inspectedChoice = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)));
            List<JsonNode> calls = java.util.stream.StreamSupport.stream(
                    inspectedChoice.path("calls").spliterator(), false).toList();
            assertEquals(2, calls.size());
            JsonNode outerCall = calls.get(0);
            JsonNode innerCall = calls.get(1);
            assertEquals("choose.ranked.lexical", outerCall.path("operationId").asText());
            assertEquals("rank.lexical", innerCall.path("operationId").asText());
            assertEquals(outerCall.path("callId").asText(), innerCall.path("parentCallId").asText());
            assertEquals("app-17", outerCall.path("result").path("selectedId").asText());
            assertEquals("app-17", innerCall.path("result").path("items").get(0).path("id").asText());

            // 3. choose.ranked.lexical resolving exact alias does NOT invoke rank.lexical; ties yield JSON null
            ObjectNode aliasInput = JSON.objectNode().put("query", "Notes");
            aliasInput.set("candidates", candidates.deepCopy());
            runtime.invoke(SemanticTestSupport.invokeParams("choose.ranked.lexical", aliasInput));
            ObjectNode inspectedAlias = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)));
            assertEquals(1, inspectedAlias.path("calls").size());
            assertEquals("app-99", inspectedAlias.path("calls").get(0).path("result").path("selectedId").asText());

            ObjectNode missInput = JSON.objectNode().put("query", "unknown");
            missInput.set("candidates", candidates.deepCopy());
            runtime.invoke(SemanticTestSupport.invokeParams("choose.ranked.lexical", missInput));
            ObjectNode inspectedMiss = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)));
            assertEquals("returned", inspectedMiss.path("execution").path("state").asText());
            assertTrue(inspectedMiss.path("calls").get(0).path("result").path("selectedId").isNull());

            // 4. Invalid candidate ID triggers recorded failure (distinct from returned null)
            ObjectNode badInput = JSON.objectNode().put("query", "firefox");
            var badCandidates = badInput.putArray("candidates");
            badCandidates.addObject().put("id", "dup").put("text", "One").putArray("aliases");
            badCandidates.addObject().put("id", "dup").put("text", "Two").putArray("aliases");
            runtime.invoke(SemanticTestSupport.invokeParams("choose.ranked.lexical", badInput));
            ObjectNode inspectedFail = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)));
            assertEquals("failed", inspectedFail.path("execution").path("state").asText());
            assertTrue(inspectedFail.path("calls").get(0).path("exception").path("type").asText()
                    .contains("IllegalArgumentException"));

            // 5. DirectInput rejects null elements in lists
            ObjectNode nullAliasInput = JSON.objectNode().put("query", "firefox");
            nullAliasInput.putArray("candidates").addObject()
                    .put("id", "a").put("text", "Firefox").putArray("aliases").addNull();
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () ->
                    runtime.invoke(SemanticTestSupport.invokeParams("choose.alias", nullAliasInput)));
        }
    }

    @Test
    void composesFileDiscoveryWithChooseTextAndLeavesFilesUntouchedOnAmbiguity() throws Exception {
        Path docsDir = Files.createTempDirectory(tempDir, "docs-");
        Path fileA = Files.writeString(docsDir.resolve("quarterly-report.txt"), "Q4 summary");
        Path fileB = Files.writeString(docsDir.resolve("meeting-notes.txt"), "Notes");
        Path runtimeDir = Files.createTempDirectory(tempDir, "runtime-");
        SemanticTestSupport.writeLexicalChoicePolicy(runtimeDir, 0.4, 0.15);

        try (var runtime = FoundationAccess.newRuntime(runtimeDir, node -> {})) {
            Map<String, Path> byId = new LinkedHashMap<>();
            var candidatesJson = JSON.arrayNode();
            int seq = 0;
            for (Path p : List.of(fileA, fileB)) {
                String id = "file-" + (++seq);
                byId.put(id, p);
                String stem = p.getFileName().toString().replace(".txt", "").replace('-', ' ');
                candidatesJson.addObject()
                        .put("id", id)
                        .put("text", stem)
                        .putArray("aliases").add(p.getFileName().toString());
            }

            // Known file resolves by ID to exact original Path
            ObjectNode reqKnown = JSON.objectNode().put("query", "quarterly report");
            reqKnown.set("candidates", candidatesJson.deepCopy());
            runtime.invoke(SemanticTestSupport.invokeParams("choose.ranked.lexical", reqKnown));
            ObjectNode inspectedKnown = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)));
            String selectedId = inspectedKnown.path("calls").get(0).path("result").path("selectedId").asText();
            assertEquals(fileA, byId.get(selectedId));

            // Unresolved query returns null and leaves files intact
            ObjectNode reqMissing = JSON.objectNode().put("query", "unrelated budget");
            reqMissing.set("candidates", candidatesJson.deepCopy());
            runtime.invoke(SemanticTestSupport.invokeParams("choose.ranked.lexical", reqMissing));
            ObjectNode inspectedMissing = runtime.request("execution.inspect",
                    JSON.objectNode().put("executionId", SemanticTestSupport.latestExecutionId(runtime)));
            assertTrue(inspectedMissing.path("calls").get(0).path("result").path("selectedId").isNull());
            assertEquals("Q4 summary", Files.readString(fileA));
            assertEquals("Notes", Files.readString(fileB));
        }
    }
}
