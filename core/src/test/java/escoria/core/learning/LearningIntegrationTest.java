package escoria.core.learning;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.learning.ClassifyExamples;
import escoria.core.FoundationAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LearningIntegrationTest {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private static final Set<String> M4_IDS = Set.of(
            "classify.examples.nearest",
            "classify.examples.nb",
            "classify.nb.fit",
            "classify.nb.fitted",
            "estimate.mean",
            "estimate.median",
            "estimate.mean.update",
            "estimate.mean.prepared",
            "match.keys",
            "match.weighted",
            "allocate.feasible.search");

    @TempDir
    Path tempDir;

    @Test
    void registersAllElevenOperationsAndClassifyExamplesFamily() throws Exception {
        try (var runtime = FoundationAccess.newRuntime(tempDir, event -> {})) {
            ObjectNode listed = runtime.request("operation.list", JSON.objectNode());
            Set<String> opIds = listed.path("operations").findValuesAsText("operationId")
                    .stream().collect(Collectors.toSet());
            assertTrue(opIds.containsAll(M4_IDS));

            for (JsonNode op : listed.path("operations")) {
                String id = op.path("operationId").asText();
                if (M4_IDS.contains(id)) {
                    assertTrue(op.path("available").asBoolean(), "Expected available operation: " + id);
                }
            }

            JsonNode classifyFamily = null;
            for (JsonNode family : listed.path("families")) {
                if (ClassifyExamples.class.getName().equals(family.path("family").asText())) {
                    classifyFamily = family;
                    break;
                }
            }
            assertTrue(classifyFamily != null);
            var availableIds = new java.util.HashSet<String>();
            classifyFamily.path("availableIds").forEach(node -> availableIds.add(node.asText()));
            assertEquals(
                    Set.of("classify.examples.nearest", "classify.examples.nb"),
                    availableIds);
        }
    }

    @Test
    void enforcesDirectInputBigDecimalRulesAndInvokesAllOperationsFromJson() throws Exception {
        try (var runtime = FoundationAccess.newRuntime(tempDir, event -> {})) {
            // DirectInput must reject numeric JSON and scientific notation for BigDecimal
            assertThrows(IllegalArgumentException.class, () -> runtime.invoke(JSON.objectNode()
                    .put("operationId", "estimate.mean")
                    .set("arguments", JSON.objectNode().set("input", JSON.objectNode()
                            .set("values", JSON.arrayNode().add(10))))));
            assertThrows(IllegalArgumentException.class, () -> runtime.invoke(JSON.objectNode()
                    .put("operationId", "estimate.mean")
                    .set("arguments", JSON.objectNode().set("input", JSON.objectNode()
                            .set("values", JSON.arrayNode().add("1e2"))))));

            // estimate.mean via DirectInput
            runtime.invoke(JSON.objectNode()
                    .put("operationId", "estimate.mean")
                    .set("arguments", JSON.objectNode().set("input", JSON.objectNode()
                            .set("values", JSON.arrayNode().add("10").add("12").add("8")))));
            JsonNode meanExit = latestExit(runtime);
            assertEquals("returned", meanExit.path("state").asText());
            assertEquals("10", meanExit.path("result").path("value").asText());
            assertEquals(3L, meanExit.path("result").path("count").asLong());

            // estimate.median via DirectInput
            runtime.invoke(JSON.objectNode()
                    .put("operationId", "estimate.median")
                    .set("arguments", JSON.objectNode().set("input", JSON.objectNode()
                            .set("values", JSON.arrayNode().add("10").add("12").add("8")))));
            JsonNode medianExit = latestExit(runtime);
            assertEquals("returned", medianExit.path("state").asText());
            assertEquals("10", medianExit.path("result").path("value").asText());

            // classify.examples.nearest via DirectInput
            runtime.invoke(JSON.objectNode()
                    .put("operationId", "classify.examples.nearest")
                    .set("arguments", JSON.objectNode().set("input", sampleClassifyInput())));
            assertEquals("invoice", latestExit(runtime).path("result").path("label").asText());

            // match.keys via DirectInput
            ObjectNode keysInput = JSON.objectNode();
            keysInput.putArray("left").add(JSON.objectNode().put("id", "a").put("key", "k"));
            keysInput.putArray("right").add(JSON.objectNode().put("id", "x").put("key", "k"));
            runtime.invoke(JSON.objectNode()
                    .put("operationId", "match.keys")
                    .set("arguments", JSON.objectNode().set("input", keysInput)));
            JsonNode keysExit = latestExit(runtime);
            assertEquals("returned", keysExit.path("state").asText());
            assertEquals("a", keysExit.path("result").path("pairs").get(0).path("leftId").asText());
            assertEquals("x", keysExit.path("result").path("pairs").get(0).path("rightId").asText());

            // match.weighted via DirectInput
            ObjectNode weightedInput = JSON.objectNode();
            weightedInput.putArray("leftIds").add("A").add("B");
            weightedInput.putArray("rightIds").add("X").add("Y");
            weightedInput.putArray("evidence")
                    .add(JSON.objectNode().put("leftId", "A").put("rightId", "X").put("weight", 9))
                    .add(JSON.objectNode().put("leftId", "A").put("rightId", "Y").put("weight", 8))
                    .add(JSON.objectNode().put("leftId", "B").put("rightId", "X").put("weight", 8));
            runtime.invoke(JSON.objectNode()
                    .put("operationId", "match.weighted")
                    .set("arguments", JSON.objectNode().set("input", weightedInput)));
            JsonNode matchExit = latestExit(runtime);
            assertEquals("returned", matchExit.path("state").asText());
            assertEquals(16L, matchExit.path("result").path("totalWeight").asLong());

            // allocate.feasible.search via DirectInput
            ObjectNode allocInput = JSON.objectNode()
                    .put("maxNodes", 10)
                    .put("maxMillis", 1000);
            allocInput.putArray("items").add(JSON.objectNode()
                    .put("id", "a").put("demand", 2)
                    .set("eligibleDestinations", JSON.arrayNode().add("x")));
            allocInput.putArray("destinations").add(JSON.objectNode()
                    .put("id", "x").put("capacity", 2));
            runtime.invoke(JSON.objectNode()
                    .put("operationId", "allocate.feasible.search")
                    .set("arguments", JSON.objectNode().set("input", allocInput)));
            JsonNode allocExit = latestExit(runtime);
            assertEquals("FEASIBLE", allocExit.path("result").path("status").asText());
            assertEquals(2L, allocExit.path("result").path("visitedNodes").asLong());
        }
    }

    @Test
    void supportsFamilySelectionPreferenceAndCustomClassifyExamplesRoutine() throws Exception {
        String routineId;
        try (var runtime = FoundationAccess.newRuntime(tempDir, event -> {})) {
            // Without preference or implementationId, selecting ClassifyExamples fails with ambiguity
            assertThrows(IllegalArgumentException.class, () -> runtime.invoke(JSON.objectNode()
                    .put("family", ClassifyExamples.class.getName())
                    .set("arguments", JSON.objectNode().set("input", sampleClassifyInput()))));

            // Explicit implementationId selection works for both implementations
            runtime.invoke(JSON.objectNode()
                    .put("family", ClassifyExamples.class.getName())
                    .put("implementationId", "classify.examples.nearest")
                    .set("arguments", JSON.objectNode().set("input", sampleClassifyInput())));
            assertEquals("invoice", latestExit(runtime).path("result").path("label").asText());

            runtime.invoke(JSON.objectNode()
                    .put("family", ClassifyExamples.class.getName())
                    .put("implementationId", "classify.examples.nb")
                    .set("arguments", JSON.objectNode().set("input", sampleClassifyInput())));
            assertEquals("invoice", latestExit(runtime).path("result").path("label").asText());

            // Save family preference for classify.examples.nb
            runtime.request("settings.save", JSON.objectNode()
                    .put("group", "familyPreferences")
                    .set("value", JSON.objectNode()
                            .put(ClassifyExamples.class.getName(), "classify.examples.nb")));
            runtime.invoke(JSON.objectNode()
                    .put("family", ClassifyExamples.class.getName())
                    .set("arguments", JSON.objectNode().set("input", sampleClassifyInput())));
            JsonNode nbExit = latestExit(runtime);
            assertEquals("classify.examples.nb", nbExit.path("operationId").asText());
            assertEquals("invoice", nbExit.path("result").path("label").asText());

            // Save a custom Routine implementing ClassifyExamples
            ObjectNode routineParams = JSON.objectNode()
                    .put("displayName", "Custom Classify Routine")
                    .put("body", """
                            var nearest = operations().require("classify.examples.nearest", ClassifyExamples.class)
                                    .call(input);
                            if (nearest.label().isPresent()) {
                                return nearest;
                            }
                            return operations().require("classify.examples.nb", ClassifyExamples.class)
                                    .call(input);
                            """);
            routineParams.set("declaration", JSON.objectNode().put("family", ClassifyExamples.class.getName()));
            ObjectNode saved = runtime.request("routine.save", routineParams);
            routineId = saved.path("routineId").asText();
        }

        // Restart CoreRuntime so the saved Routine is compiled and loaded, then select it as family preference
        try (var restarted = FoundationAccess.newRuntime(tempDir, event -> {})) {
            restarted.request("settings.save", JSON.objectNode()
                    .put("group", "familyPreferences")
                    .set("value", JSON.objectNode()
                            .put(ClassifyExamples.class.getName(), routineId)));

            restarted.invoke(JSON.objectNode()
                    .put("family", ClassifyExamples.class.getName())
                    .set("arguments", JSON.objectNode().set("input", sampleClassifyInput())));
            JsonNode routineExit = latestExit(restarted);
            assertEquals(routineId, routineExit.path("operationId").asText());
            assertEquals("returned", routineExit.path("state").asText());
            assertEquals("invoice", routineExit.path("result").path("label").asText());
        }
    }

    @Test
    void supportsAdvancePreparationReuseAcrossSeparateCoreRuntimeInstances() throws Exception {
        JsonNode retainedNbModel;
        JsonNode retainedMeanState;

        // First CoreRuntime instance: fit NB model and update mean state
        try (var first = FoundationAccess.newRuntime(tempDir, event -> {})) {
            ObjectNode examples = JSON.objectNode();
            examples.putArray("examples")
                    .add(JSON.objectNode().put("label", "invoice").put("text", "invoice invoice"))
                    .add(JSON.objectNode().put("label", "meeting").put("text", "meeting meeting"));
            first.invoke(JSON.objectNode()
                    .put("operationId", "classify.nb.fit")
                    .set("arguments", JSON.objectNode().set("input", examples)));
            retainedNbModel = latestExit(first).path("result");

            ObjectNode updateReq = JSON.objectNode();
            updateReq.set("previous", JSON.objectNode().put("count", 3).put("sum", "30"));
            updateReq.putArray("added").add("20");
            first.invoke(JSON.objectNode()
                    .put("operationId", "estimate.mean.update")
                    .set("arguments", JSON.objectNode().set("input", updateReq)));
            retainedMeanState = latestExit(first).path("result");
            assertEquals(4L, retainedMeanState.path("count").asLong());
            assertEquals("50", retainedMeanState.path("sum").asText());
        }

        // Second independent CoreRuntime instance: reuse retained JSON artifacts without raw data
        try (var second = FoundationAccess.newRuntime(tempDir, event -> {})) {
            ObjectNode classifyNbReq = JSON.objectNode()
                    .put("text", "invoice");
            classifyNbReq.set("model", retainedNbModel);
            second.invoke(JSON.objectNode()
                    .put("operationId", "classify.nb.fitted")
                    .set("arguments", JSON.objectNode().set("input", classifyNbReq)));
            JsonNode nbExit = latestExit(second);
            assertEquals("invoice", nbExit.path("result").path("label").asText());

            second.invoke(JSON.objectNode()
                    .put("operationId", "estimate.mean.prepared")
                    .set("arguments", JSON.objectNode().set("input", retainedMeanState)));
            JsonNode preparedExit = latestExit(second);
            assertEquals("12.5", preparedExit.path("result").path("value").asText());
            assertEquals(4L, preparedExit.path("result").path("count").asLong());
        }
    }

    @Test
    void nestedRoutineComposesUpdateAndPreparedMeanAndReportsTrace() throws Exception {
        String routineId;
        try (var runtime = FoundationAccess.newRuntime(tempDir, event -> {})) {
            ObjectNode routineParams = JSON.objectNode()
                    .put("displayName", "Update and Prepare Mean")
                    .put("body", """
                            var state = operations().require("estimate.mean.update",
                                    UpdateMeanRequest.class, MeanState.class).call(input);
                            return operations().require("estimate.mean.prepared",
                                    MeanState.class, Estimate.class).call(state);
                            """);
            routineParams.set("declaration", JSON.objectNode()
                    .put("inputType", "UpdateMeanRequest")
                    .put("outputType", "Estimate"));
            ObjectNode saved = runtime.request("routine.save", routineParams);
            routineId = saved.path("routineId").asText();
        }

        try (var restarted = FoundationAccess.newRuntime(tempDir, event -> {})) {
            ObjectNode updateReq = JSON.objectNode();
            updateReq.set("previous", JSON.objectNode().put("count", 0).put("sum", "0"));
            updateReq.putArray("added").add("10").add("12").add("8");
            restarted.invoke(JSON.objectNode()
                    .put("operationId", routineId)
                    .set("arguments", JSON.objectNode().set("input", updateReq)));

            String execId = restarted.request("execution.list", JSON.objectNode())
                    .path("executions").get(0).path("executionId").asText();
            JsonNode inspection = restarted.request("execution.inspect",
                    JSON.objectNode().put("executionId", execId));
            assertEquals("returned", inspection.path("execution").path("state").asText());
            assertEquals(3, inspection.path("calls").size());
            assertEquals("10", inspection.path("calls").get(0).path("result").path("value").asText());
            assertFalse(inspection.path("calls").get(1).path("result").isMissingNode());

            // Pre-interrupted CoreRuntime invocation records InterruptedException failure
            ObjectNode allocInput = JSON.objectNode()
                    .put("maxNodes", 10)
                    .put("maxMillis", 1000);
            allocInput.putArray("items").add(JSON.objectNode()
                    .put("id", "a").put("demand", 2)
                    .set("eligibleDestinations", JSON.arrayNode().add("x")));
            allocInput.putArray("destinations").add(JSON.objectNode()
                    .put("id", "x").put("capacity", 2));
            Thread.currentThread().interrupt();
            try {
                restarted.invoke(JSON.objectNode()
                        .put("operationId", "allocate.feasible.search")
                        .set("arguments", JSON.objectNode().set("input", allocInput)));
            } finally {
                Thread.interrupted();
            }
            JsonNode failedExit = latestExit(restarted);
            assertEquals("failed", failedExit.path("state").asText());
            assertEquals(InterruptedException.class.getName(), failedExit.path("exception").path("type").asText());
        }
    }

    private static ObjectNode sampleClassifyInput() {
        ObjectNode input = JSON.objectNode().put("text", "invoice");
        input.putArray("examples")
                .add(JSON.objectNode().put("label", "invoice").put("text", "invoice invoice"))
                .add(JSON.objectNode().put("label", "meeting").put("text", "meeting meeting"));
        return input;
    }

    private static JsonNode latestExit(FoundationAccess.CoreRuntimeHandle runtime) throws Exception {
        ObjectNode list = runtime.request("execution.list", JSON.objectNode());
        String executionId = list.path("executions").get(0).path("executionId").asText();
        ObjectNode detail = runtime.request("execution.inspect",
                JSON.objectNode().put("executionId", executionId));
        return detail.path("calls").get(0);
    }
}
