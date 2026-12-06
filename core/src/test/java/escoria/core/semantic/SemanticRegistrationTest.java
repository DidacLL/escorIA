package escoria.core.semantic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.semantic.ChooseText;
import escoria.callable.semantic.RankText;
import escoria.callable.semantic.RetrieveText;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.TextCandidate;
import escoria.core.FoundationAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static escoria.core.semantic.SemanticTestSupport.JSON;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** T1: Registration, availability, family metadata, and policy preference switching tests. */
class SemanticRegistrationTest {
    private static final Set<String> EXPECTED_AVAILABLE_DEFAULT = Set.of(
            "compare.exact",
            "compare.edit",
            "compare.tokens",
            "represent.lexical",
            "retrieve.lexical",
            "rank.lexical",
            "retrieve.prepared.lexical",
            "retrieve.prepared.e5",
            "choose.alias",
            "judge.text-condition");

    private static final Set<String> EXPECTED_UNAVAILABLE_DEFAULT = Set.of(
            "compare.e5",
            "represent.e5",
            "retrieve.e5",
            "rank.e5",
            "choose.ranked.lexical",
            "choose.ranked.e5",
            "choose.criterion.qwen",
            "judge.support.qwen");

    @TempDir
    Path tempDir;

    @Test
    void registersAll18SemanticOperationsAndReportsDefaultAvailabilityAndFamilies() throws IOException {
        try (var runtime = FoundationAccess.newRuntime(tempDir, node -> {})) {
            ObjectNode list = runtime.request("operation.list", JSON.objectNode());
            Map<String, JsonNode> opsById = new LinkedHashMap<>();
            for (JsonNode op : list.path("operations")) {
                opsById.put(op.path("operationId").asText(), op);
            }

            for (String id : EXPECTED_AVAILABLE_DEFAULT) {
                JsonNode op = opsById.get(id);
                assertTrue(op != null, "Missing semantic operation: " + id);
                assertTrue(op.path("available").asBoolean(), "Expected available by default: " + id);
                assertTrue(op.path("reason").isMissingNode() || op.path("reason").isNull());
            }
            for (String id : EXPECTED_UNAVAILABLE_DEFAULT) {
                JsonNode op = opsById.get(id);
                assertTrue(op != null, "Missing semantic operation: " + id);
                assertFalse(op.path("available").asBoolean(), "Expected unavailable by default: " + id);
                assertFalse(op.path("reason").asText("").isBlank(), "Expected nonblank reason for: " + id);
            }

            // retrieve.prepared.e5 must remain available even with E5 disabled.
            assertTrue(opsById.get("retrieve.prepared.e5").path("available").asBoolean());

            Map<String, JsonNode> families = new LinkedHashMap<>();
            for (JsonNode family : list.path("families")) {
                families.put(family.path("family").asText(), family);
            }

            assertEquals(List.of("rank.lexical"), arrayStrings(families.get(RankText.class.getName()).path("availableIds")));
            assertEquals(List.of("retrieve.lexical"), arrayStrings(families.get(RetrieveText.class.getName()).path("availableIds")));
            assertEquals(List.of("choose.alias"), arrayStrings(families.get(ChooseText.class.getName()).path("availableIds")));

            // Only choose.alias is available in ChooseText by default, so family invocation succeeds without preference.
            ObjectNode input = JSON.objectNode().put("query", "Firefox");
            input.putArray("candidates").addObject()
                    .put("id", "app-1")
                    .put("text", "Mozilla Firefox")
                    .putArray("aliases").add("Firefox");
            runtime.invoke(SemanticTestSupport.invokeFamilyParams(ChooseText.class.getName(), null, input));
            String execId = SemanticTestSupport.latestExecutionId(runtime);
            ObjectNode inspected = runtime.request("execution.inspect", JSON.objectNode().put("executionId", execId));
            assertEquals("app-1", inspected.path("calls").get(0).path("result").path("selectedId").asText());
        }
    }

    @Test
    void enablesChooseRankedLexicalAfterSavingPolicyAndEnforcesFamilyPreferenceRules() throws IOException {
        try (var runtime = FoundationAccess.newRuntime(tempDir, node -> {})) {
            ObjectNode saveParams = JSON.objectNode().put("group", "choose.ranked.lexical");
            saveParams.set("value", JSON.objectNode().put("minimum", 0.5).put("lead", 0.2));
            ObjectNode saved = runtime.request("settings.save", saveParams);
            assertTrue(saved.path("restartRequired").asBoolean());
            assertTrue(saved.path("problems").isEmpty());
        }

        try (var restarted = FoundationAccess.newRuntime(tempDir, node -> {})) {
            ObjectNode list = restarted.request("operation.list", JSON.objectNode());
            Map<String, JsonNode> opsById = new LinkedHashMap<>();
            for (JsonNode op : list.path("operations")) {
                opsById.put(op.path("operationId").asText(), op);
            }
            assertTrue(opsById.get("choose.ranked.lexical").path("available").asBoolean());

            ObjectNode input = JSON.objectNode().put("query", "firefox browser");
            var candidates = input.putArray("candidates");
            candidates.addObject().put("id", "app-1").put("text", "Firefox web browser").putArray("aliases");
            candidates.addObject().put("id", "app-2").put("text", "Notes").putArray("aliases");

            // Now 2 ChooseText implementations are available, so ambiguous family call without preference fails.
            assertThrows(IllegalArgumentException.class, () ->
                    restarted.invoke(SemanticTestSupport.invokeFamilyParams(ChooseText.class.getName(), null, input)));

            // Unavailable saved preference fails cleanly without silent fallback.
            ObjectNode badPref = JSON.objectNode().put("group", "familyPreferences");
            badPref.set("value", JSON.objectNode().put(ChooseText.class.getName(), "choose.ranked.e5"));
            restarted.request("settings.save", badPref);
            assertThrows(IllegalArgumentException.class, () ->
                    restarted.invoke(SemanticTestSupport.invokeFamilyParams(ChooseText.class.getName(), null, input)));

            // Explicit valid preference selects choose.ranked.lexical.
            ObjectNode goodPref = JSON.objectNode().put("group", "familyPreferences");
            goodPref.set("value", JSON.objectNode().put(ChooseText.class.getName(), "choose.ranked.lexical"));
            restarted.request("settings.save", goodPref);

            restarted.invoke(SemanticTestSupport.invokeFamilyParams(ChooseText.class.getName(), null, input));
            String execId = SemanticTestSupport.latestExecutionId(restarted);
            ObjectNode inspected = restarted.request("execution.inspect", JSON.objectNode().put("executionId", execId));
            assertEquals("choose.ranked.lexical", inspected.path("execution").path("operationId").asText());
            assertEquals("app-1", inspected.path("calls").get(0).path("result").path("selectedId").asText());
        }
    }

    @Test
    void keepsInvalidRankedPolicyUnavailableWithoutFallback() throws IOException {
        Path invalidDir = Files.createTempDirectory(tempDir, "invalid-policy-");
        SemanticTestSupport.writeLexicalChoicePolicy(invalidDir, 0.0, 0.2);

        try (var runtime = FoundationAccess.newRuntime(invalidDir, node -> {})) {
            ObjectNode list = runtime.request("operation.list", JSON.objectNode());
            JsonNode rankedChoice = null;
            for (JsonNode op : list.path("operations")) {
                if ("choose.ranked.lexical".equals(op.path("operationId").asText())) {
                    rankedChoice = op;
                }
            }
            assertFalse(rankedChoice.path("available").asBoolean());
            assertThrows(IllegalArgumentException.class, () -> runtime.invoke(
                    SemanticTestSupport.invokeParams("choose.ranked.lexical", JSON.objectNode())));
        }

        var ops = SemanticTestSupport.newDefaultOperations(tempDir.resolve("direct-unconfigured"));
        assertThrows(IllegalArgumentException.class, () -> ops.require("choose.ranked.lexical", ChooseText.class));
        assertEquals("choose.alias", ops.preferred(ChooseText.class).getClass().getSimpleName().equals("Alias")
                ? "choose.alias" : "other");
        // Verify preferred works cleanly without calling Operations internals
        SelectionRequest req = new SelectionRequest("a", List.of(new TextCandidate("1", "a", List.of())));
        assertEquals("1", assertDoesNotThrowCall(ops.preferred(ChooseText.class), req));
    }

    private static String assertDoesNotThrowCall(ChooseText choose, SelectionRequest req) {
        try {
            return choose.call(req).selectedId().orElseThrow();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static List<String> arrayStrings(JsonNode array) {
        return java.util.stream.StreamSupport.stream(array.spliterator(), false)
                .map(JsonNode::asText)
                .toList();
    }
}
