package escoria.core.semantic;

import escoria.callable.OperationCall;
import escoria.callable.semantic.PreparedCandidate;
import escoria.callable.semantic.RankText;
import escoria.callable.semantic.RankedResult;
import escoria.callable.semantic.RetrievalRequest;
import escoria.callable.semantic.RetrieveText;
import escoria.callable.semantic.RetrievedResult;
import escoria.callable.semantic.Score;
import escoria.callable.semantic.ScoredId;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.SparseRetrievalRequest;
import escoria.callable.semantic.SparseText;
import escoria.callable.semantic.TextCandidate;
import escoria.callable.semantic.TextInput;
import escoria.core.Operations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** T3: Lexical ranking, retrieval, and prepared sparse retrieval tests. */
class LexicalRetrievalTest {
    @TempDir
    Path tempDir;

    @Test
    void ranksAndRetrievesLexicallyWithStableTieOrderAndZeroEmptySetScore() throws Exception {
        Operations ops = SemanticTestSupport.newDefaultOperations(tempDir);
        RankText rank = ops.require("rank.lexical", RankText.class);
        RetrieveText retrieve = ops.require("retrieve.lexical", RetrieveText.class);

        List<TextCandidate> candidates = List.of(
                new TextCandidate("a", "Mozilla Firefox", List.of()),
                new TextCandidate("b", "Firefox", List.of()),
                new TextCandidate("c", "Notes", List.of()),
                new TextCandidate("d", "Firefox", List.of()));

        RankedResult ranked = rank.call(new SelectionRequest("firefox", candidates));
        assertEquals(List.of(
                        new ScoredId("b", new Score("lexical-relevance-jaccard", 1.0)),
                        new ScoredId("d", new Score("lexical-relevance-jaccard", 1.0)),
                        new ScoredId("a", new Score("lexical-relevance-jaccard", 0.5)),
                        new ScoredId("c", new Score("lexical-relevance-jaccard", 0.0))),
                ranked.items());

        assertEquals(ranked.items().subList(0, 2),
                retrieve.call(new RetrievalRequest("firefox", candidates, 2)).hits());
        assertEquals(ranked.items(),
                retrieve.call(new RetrievalRequest("firefox", candidates, 10)).hits());
        assertEquals(List.of(),
                retrieve.call(new RetrievalRequest("firefox", candidates, 0)).hits());
        assertEquals(List.of(),
                rank.call(new SelectionRequest("firefox", List.of())).items());
        assertEquals(List.of(),
                retrieve.call(new RetrievalRequest("firefox", List.of(), 5)).hits());

        // Relevance score for empty token sets is 0.0 (unlike compare.tokens).
        RetrievedResult punctuationQuery = retrieve.call(new RetrievalRequest(
                "...", List.of(new TextCandidate("p1", "...", List.of())), 5));
        assertEquals(List.of(new ScoredId("p1", new Score("lexical-relevance-jaccard", 0.0))),
                punctuationQuery.hits());
    }

    @Test
    void rejectsInvalidQueriesCandidatesAndNegativeLimitsEvenAtZeroLimit() throws Exception {
        Operations ops = SemanticTestSupport.newDefaultOperations(tempDir);
        RankText rank = ops.require("rank.lexical", RankText.class);
        RetrieveText retrieve = ops.require("retrieve.lexical", RetrieveText.class);

        List<TextCandidate> duplicateIds = List.of(
                new TextCandidate("dup", "Alpha", List.of()),
                new TextCandidate("dup", "Beta", List.of()));

        assertThrows(IllegalArgumentException.class, () -> rank.call(new SelectionRequest("   ", List.of())));
        assertThrows(IllegalArgumentException.class, () -> retrieve.call(new RetrievalRequest("   ", List.of(), 0)));
        assertThrows(IllegalArgumentException.class, () -> retrieve.call(new RetrievalRequest("q", List.of(), -1)));
        assertThrows(IllegalArgumentException.class, () -> rank.call(new SelectionRequest("q", duplicateIds)));
        assertThrows(IllegalArgumentException.class, () -> retrieve.call(new RetrievalRequest("q", duplicateIds, 0)));
        assertThrows(IllegalArgumentException.class, () -> retrieve.call(new RetrievalRequest(
                "q", List.of(new TextCandidate(" ", "Alpha", List.of())), 0)));
        assertThrows(IllegalArgumentException.class, () -> retrieve.call(new RetrievalRequest(
                "q", List.of(new TextCandidate("1", "  ", List.of())), 0)));
        assertThrows(IllegalArgumentException.class, () -> retrieve.call(new RetrievalRequest(
                "q", List.of(new TextCandidate("1", "Alpha", List.of(" "))), 0)));
    }

    @Test
    void retrievesPreparedSparseRepresentationsWithParityStrictValidationAndUpdateWorkflow() throws Exception {
        Operations ops = SemanticTestSupport.newDefaultOperations(tempDir);
        OperationCall<TextInput, SparseText> represent =
                ops.require("represent.lexical", TextInput.class, SparseText.class);
        OperationCall<SparseRetrievalRequest, RetrievedResult> prepared =
                ops.require("retrieve.prepared.lexical", SparseRetrievalRequest.class, RetrievedResult.class);
        RetrieveText raw = ops.require("retrieve.lexical", RetrieveText.class);

        List<TextCandidate> docs = List.of(
                new TextCandidate("p1", "Mozilla Firefox", List.of()),
                new TextCandidate("p2", "Firefox", List.of()),
                new TextCandidate("p3", "...", List.of()));
        Map<String, SparseText> retained = new LinkedHashMap<>();
        for (TextCandidate doc : docs) {
            retained.put(doc.id(), represent.call(new TextInput(doc.text())));
        }

        SparseText qRep = represent.call(new TextInput("firefox"));
        List<PreparedCandidate<SparseText>> preparedList = retained.entrySet().stream()
                .map(e -> new PreparedCandidate<>(e.getKey(), e.getValue()))
                .toList();

        assertEquals(
                raw.call(new RetrievalRequest("firefox", docs, 10)).hits(),
                prepared.call(new SparseRetrievalRequest(qRep, preparedList, 10)).hits());

        // Punctuation-only query & candidate parity -> 0.0
        assertEquals(
                raw.call(new RetrievalRequest("...", docs, 10)).hits(),
                prepared.call(new SparseRetrievalRequest(new SparseText(List.of()), preparedList, 10)).hits());

        // Edit one passage, re-represent, replace, and re-retrieve.
        retained.put("p3", represent.call(new TextInput("Firefox release notes")));
        List<PreparedCandidate<SparseText>> updatedList = retained.entrySet().stream()
                .map(e -> new PreparedCandidate<>(e.getKey(), e.getValue()))
                .toList();
        RetrievedResult afterUpdate = prepared.call(new SparseRetrievalRequest(qRep, updatedList, 3));
        assertEquals(List.of("p2", "p1", "p3"),
                afterUpdate.hits().stream().map(ScoredId::id).toList());

        // Strict canonical/sorted/distinct/unique validation even at limit == 0
        assertThrows(IllegalArgumentException.class, () -> prepared.call(
                new SparseRetrievalRequest(new SparseText(List.of("Firefox")), List.of(), 0)));
        assertThrows(IllegalArgumentException.class, () -> prepared.call(
                new SparseRetrievalRequest(new SparseText(List.of("beta", "alpha")), List.of(), 0)));
        assertThrows(IllegalArgumentException.class, () -> prepared.call(
                new SparseRetrievalRequest(new SparseText(List.of("alpha", "alpha")), List.of(), 0)));
        assertThrows(IllegalArgumentException.class, () -> prepared.call(
                new SparseRetrievalRequest(new SparseText(List.of("a b")), List.of(), 0)));
        assertThrows(IllegalArgumentException.class, () -> prepared.call(
                new SparseRetrievalRequest(new SparseText(List.of("...")), List.of(), 0)));
        assertThrows(IllegalArgumentException.class, () -> prepared.call(
                new SparseRetrievalRequest(qRep, List.of(
                        new PreparedCandidate<>("p1", new SparseText(List.of("beta", "alpha")))), 0)));
        assertThrows(IllegalArgumentException.class, () -> prepared.call(
                new SparseRetrievalRequest(qRep, List.of(
                        new PreparedCandidate<>("p1", qRep),
                        new PreparedCandidate<>("p1", qRep)), 0)));
        assertThrows(IllegalArgumentException.class, () -> prepared.call(
                new SparseRetrievalRequest(qRep, List.of(
                        new PreparedCandidate<>("  ", qRep)), 0)));
        assertThrows(IllegalArgumentException.class, () -> prepared.call(
                new SparseRetrievalRequest(qRep, List.of(), -1)));
    }
}
