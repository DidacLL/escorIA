package escoria.core.semantic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.OperationCall;
import escoria.callable.semantic.DenseRetrievalRequest;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.E5Role;
import escoria.callable.semantic.PreparedCandidate;
import escoria.callable.semantic.RetrievedResult;
import escoria.callable.semantic.ScoredId;
import escoria.core.FoundationAccess;
import escoria.core.Operations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static escoria.core.semantic.SemanticTestSupport.JSON;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** T4: Offline retrieve.prepared.e5 tests running with E5Encoder completely disabled. */
class PreparedE5RetrievalTest {
    @TempDir
    Path tempDir;

    @Test
    void scoresAndOrdersPreparedDenseVectorsOfflineWithE5Disabled() throws Exception {
        Operations ops = SemanticTestSupport.newDefaultOperations(tempDir);
        OperationCall<DenseRetrievalRequest, RetrievedResult> preparedE5 =
                ops.require("retrieve.prepared.e5", DenseRetrievalRequest.class, RetrievedResult.class);

        DenseText query = new DenseText(E5Role.QUERY, SemanticTestSupport.basisVector(0));
        DenseText pHigh = new DenseText(E5Role.PASSAGE, SemanticTestSupport.weightedVector(0, 0.8, 1, 0.6));
        DenseText pTieA = new DenseText(E5Role.PASSAGE, SemanticTestSupport.weightedVector(0, 0.5, 2, 0.5));
        DenseText pTieB = new DenseText(E5Role.PASSAGE, SemanticTestSupport.weightedVector(0, 0.5, 3, 0.5));
        DenseText pNeg = new DenseText(E5Role.PASSAGE, SemanticTestSupport.weightedVector(0, -0.6, 4, 0.8));

        List<PreparedCandidate<DenseText>> collection = List.of(
                new PreparedCandidate<>("neg", pNeg),
                new PreparedCandidate<>("tie-a", pTieA),
                new PreparedCandidate<>("high", pHigh),
                new PreparedCandidate<>("tie-b", pTieB));

        RetrievedResult top3 = preparedE5.call(new DenseRetrievalRequest(query, collection, 3));
        assertEquals(List.of("high", "tie-a", "tie-b"),
                top3.hits().stream().map(ScoredId::id).toList());
        assertEquals("e5-qp-cosine", top3.hits().getFirst().score().measure());
        assertEquals(0.8, top3.hits().getFirst().score().value(), 1e-6);

        RetrievedResult all = preparedE5.call(new DenseRetrievalRequest(query, collection, 10));
        assertEquals(4, all.hits().size());
        assertEquals("neg", all.hits().get(3).id());
        assertTrue(all.hits().get(3).score().value() < 0.0);

        assertEquals(List.of(), preparedE5.call(new DenseRetrievalRequest(query, collection, 0)).hits());
        assertEquals(List.of(), preparedE5.call(new DenseRetrievalRequest(query, List.of(), 5)).hits());
    }

    @Test
    void validatesRolesUniqueIdsLimitAndDenseTextInvariantsEvenAtZeroLimit() throws Exception {
        Operations ops = SemanticTestSupport.newDefaultOperations(tempDir);
        OperationCall<DenseRetrievalRequest, RetrievedResult> preparedE5 =
                ops.require("retrieve.prepared.e5", DenseRetrievalRequest.class, RetrievedResult.class);

        DenseText query = new DenseText(E5Role.QUERY, SemanticTestSupport.basisVector(0));
        DenseText wrongRoleQuery = new DenseText(E5Role.PASSAGE, SemanticTestSupport.basisVector(0));
        DenseText passage = new DenseText(E5Role.PASSAGE, SemanticTestSupport.basisVector(0));

        assertThrows(IllegalArgumentException.class, () -> preparedE5.call(
                new DenseRetrievalRequest(wrongRoleQuery, List.of(), 0)));
        assertThrows(IllegalArgumentException.class, () -> preparedE5.call(
                new DenseRetrievalRequest(query, List.of(new PreparedCandidate<>("p1", query)), 0)));
        assertThrows(IllegalArgumentException.class, () -> preparedE5.call(
                new DenseRetrievalRequest(query, List.of(new PreparedCandidate<>("  ", passage)), 0)));
        assertThrows(IllegalArgumentException.class, () -> preparedE5.call(
                new DenseRetrievalRequest(query, List.of(
                        new PreparedCandidate<>("p1", passage),
                        new PreparedCandidate<>("p1", passage)), 0)));
        assertThrows(IllegalArgumentException.class, () -> preparedE5.call(
                new DenseRetrievalRequest(query, List.of(), -1)));

        // DenseText contract guards dimension, zero norm, NaN, non-unit norm
        assertThrows(IllegalArgumentException.class, () -> new DenseText(E5Role.QUERY, new float[383]));
        assertThrows(IllegalArgumentException.class, () -> new DenseText(E5Role.QUERY, new float[384]));
        float[] nanVec = SemanticTestSupport.basisVector(0);
        nanVec[1] = Float.NaN;
        assertThrows(IllegalArgumentException.class, () -> new DenseText(E5Role.QUERY, nanVec));
        float[] scaled = SemanticTestSupport.basisVector(0);
        scaled[0] = 2.0f;
        assertThrows(IllegalArgumentException.class, () -> new DenseText(E5Role.QUERY, scaled));
    }

    @Test
    void roundTripsDenseVectorsAcrossSeparateOfflineCoreRuntimes() throws Exception {
        ObjectNode savedPayload = JSON.objectNode();
        savedPayload.put("role", "PASSAGE");
        ArrayNode values = savedPayload.putArray("values");
        for (float v : SemanticTestSupport.basisVector(0)) {
            values.add(v);
        }

        try (var runtime = FoundationAccess.newRuntime(tempDir, node -> {})) {
            ObjectNode queryNode = JSON.objectNode().put("role", "QUERY");
            ArrayNode qValues = queryNode.putArray("values");
            for (float v : SemanticTestSupport.basisVector(0)) {
                qValues.add(v);
            }
            ObjectNode req = JSON.objectNode();
            req.set("query", queryNode);
            req.putArray("collection").addObject().put("id", "doc-1").set("representation", savedPayload);
            req.put("limit", 1);

            runtime.invoke(SemanticTestSupport.invokeParams("retrieve.prepared.e5", req));
            String execId = SemanticTestSupport.latestExecutionId(runtime);
            ObjectNode inspected = runtime.request("execution.inspect", JSON.objectNode().put("executionId", execId));
            JsonNode hits = inspected.path("calls").get(0).path("result").path("hits");
            assertEquals("doc-1", hits.get(0).path("id").asText());
            assertEquals(1.0, hits.get(0).path("score").path("value").asDouble(), 1e-6);
        }
    }
}
