package escoria.core.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.learning.AllocationDestination;
import escoria.callable.learning.AllocationItem;
import escoria.callable.learning.AllocationRequest;
import escoria.callable.learning.AllocationResult;
import escoria.callable.learning.AllocationStatus;
import escoria.callable.learning.Classification;
import escoria.callable.learning.ClassifyExamples;
import escoria.callable.learning.ClassifyExamplesRequest;
import escoria.callable.learning.ClassifyNbRequest;
import escoria.callable.learning.Correspondences;
import escoria.callable.learning.Estimate;
import escoria.callable.learning.FitNbRequest;
import escoria.callable.learning.KeyedItem;
import escoria.callable.learning.LabeledText;
import escoria.callable.learning.MatchKeysRequest;
import escoria.callable.learning.MeanState;
import escoria.callable.learning.NbLabel;
import escoria.callable.learning.NbModel;
import escoria.callable.learning.Observations;
import escoria.callable.learning.PairEvidence;
import escoria.callable.learning.UpdateMeanRequest;
import escoria.callable.learning.WeightedMatch;
import escoria.callable.learning.WeightedMatchRequest;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseText;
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
import escoria.callable.semantic.RankedResult;
import escoria.callable.semantic.RetrievalRequest;
import escoria.callable.semantic.RetrieveText;
import escoria.callable.semantic.RetrievedResult;
import escoria.callable.semantic.Score;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.SparseRetrievalRequest;
import escoria.callable.semantic.SparseText;
import escoria.callable.semantic.TextCandidate;
import escoria.callable.semantic.TextCriterion;
import escoria.callable.semantic.TextCriterionMode;
import escoria.callable.semantic.TextInput;
import escoria.callable.semantic.TextPair;
import escoria.callable.text.EvidenceRequest;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.ExtractEvidence;
import escoria.callable.text.LineForm;
import escoria.callable.text.LineFormatRequest;
import escoria.callable.text.PatternExtractionRequest;
import escoria.callable.text.ReformulateText;
import escoria.callable.text.ReformulationRequest;
import escoria.callable.text.ReformulationResult;
import escoria.callable.text.SummarizeText;
import escoria.callable.text.SummaryRequest;
import escoria.callable.text.SummaryResult;
import escoria.callable.text.TextPart;
import escoria.callable.text.TextSpan;
import escoria.core.e2e.E2ESupport.CoreHarness;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static escoria.core.e2e.E2ESupport.FAMILY_CHOOSE_TEXT;
import static escoria.core.e2e.E2ESupport.FAMILY_CLASSIFY_EXAMPLES;
import static escoria.core.e2e.E2ESupport.FAMILY_EXTRACT_EVIDENCE;
import static escoria.core.e2e.E2ESupport.FAMILY_RANK_TEXT;
import static escoria.core.e2e.E2ESupport.FAMILY_REFORMULATE_TEXT;
import static escoria.core.e2e.E2ESupport.FAMILY_RETRIEVE_TEXT;
import static escoria.core.e2e.E2ESupport.FAMILY_SUMMARIZE_TEXT;
import static escoria.core.e2e.E2ESupport.arr;
import static escoria.core.e2e.E2ESupport.assertFeasibleAllocationWitness;
import static escoria.core.e2e.E2ESupport.assertUnitDenseVector;
import static escoria.core.e2e.E2ESupport.candidate;
import static escoria.core.e2e.E2ESupport.childCalls;
import static escoria.core.e2e.E2ESupport.dot;
import static escoria.core.e2e.E2ESupport.labeledText;
import static escoria.core.e2e.E2ESupport.newDirectRuntime;
import static escoria.core.e2e.E2ESupport.obj;
import static escoria.core.e2e.E2ESupport.rootCall;
import static escoria.core.e2e.E2ESupport.seedFamilyPreferences;
import static escoria.core.e2e.E2ESupport.seedLocalE5Enabled;
import static escoria.core.e2e.E2ESupport.seedLocalQwenEnabled;
import static escoria.core.e2e.E2ESupport.seedNb;
import static escoria.core.e2e.E2ESupport.seedNearest;
import static escoria.core.e2e.E2ESupport.seedPlaceholderQwenEnabled;
import static escoria.core.e2e.E2ESupport.seedRankedE5;
import static escoria.core.e2e.E2ESupport.seedRankedLexical;
import static escoria.core.e2e.E2ESupport.seedStopwords;
import static escoria.core.e2e.E2ESupport.syntheticDenseText;
import static escoria.core.e2e.E2ESupport.textPart;
import static escoria.core.e2e.E2ESupport.toJson;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tier 1: Happy-path feature coverage across all 36 Plan D Operations (>= 5 cases each = 180 tests).
 */
class Tier1FeatureCoverageTest {

    @TempDir
    Path tempDir;

    // =========================================================================
    // T1.A Semantic Selection (18 x 5 = 90)
    // =========================================================================

    // --- 1. compare.exact ---

    @Test
    void t1CmpExact01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("compare.exact");
            assertTrue(op.path("available").asBoolean());
            assertTrue(op.path("family").isNull());
            assertEquals(TextPair.class.getName(), op.path("inputType").asText());
            assertEquals(Score.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1CmpExact02_identicalStringsScoreOne() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Score score = h.invokeResultAs("compare.exact",
                    obj().put("left", "Firefox").put("right", "Firefox"), Score.class);
            assertEquals("unicode-exact", score.measure());
            assertEquals(1.0, score.value(), 1e-12);
        }
    }

    @Test
    void t1CmpExact03_caseMismatchScoresZero() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Score score = h.invokeResultAs("compare.exact",
                    obj().put("left", "Firefox").put("right", "firefox"), Score.class);
            assertEquals("unicode-exact", score.measure());
            assertEquals(0.0, score.value(), 1e-12);
        }
    }

    @Test
    void t1CmpExact04_directRequireNoNormalization() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require("compare.exact", TextPair.class, Score.class);
            assertEquals(1.0, op.call(new TextPair("Café", "Café")).value(), 1e-12);
            assertEquals(0.0, op.call(new TextPair("Cafe\u0301", "Café")).value(), 1e-12);
        }
    }

    @Test
    void t1CmpExact05_emptyAndTrailingWhitespace() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Score empty = h.invokeResultAs("compare.exact",
                    obj().put("left", "").put("right", ""), Score.class);
            assertEquals(1.0, empty.value(), 1e-12);

            Score trailing = h.invokeResultAs("compare.exact",
                    obj().put("left", "a ").put("right", "a"), Score.class);
            assertEquals(0.0, trailing.value(), 1e-12);
        }
    }

    // --- 2. compare.edit ---

    @Test
    void t1CmpEdit01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("compare.edit");
            assertTrue(op.path("available").asBoolean());
            assertEquals(TextPair.class.getName(), op.path("inputType").asText());
            assertEquals(Score.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1CmpEdit02_caseFoldedEqual() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Score score = h.invokeResultAs("compare.edit",
                    obj().put("left", "Firefox").put("right", "firefox"), Score.class);
            assertEquals("normalized-codepoint-edit", score.measure());
            assertEquals(1.0, score.value(), 1e-12);
        }
    }

    @Test
    void t1CmpEdit03_singleSubstitutionTwoThirds() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Score score = h.invokeResultAs("compare.edit",
                    obj().put("left", "cat").put("right", "cut"), Score.class);
            assertEquals("normalized-codepoint-edit", score.measure());
            assertEquals(2.0 / 3.0, score.value(), 1e-12);
        }
    }

    @Test
    void t1CmpEdit04_nfcVsNfdAndWhitespace() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require("compare.edit", TextPair.class, Score.class);
            Score sameAccent = op.call(new TextPair("  Café ", "cafe\u0301"));
            assertEquals("normalized-codepoint-edit", sameAccent.measure());
            assertEquals(1.0, sameAccent.value(), 1e-12);
        }
    }

    @Test
    void t1CmpEdit05_codePointSurrogatePairLength() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Score score = h.invokeResultAs("compare.edit",
                    obj().put("left", "A\uD83D\uDE00B").put("right", "A\uD83D\uDE0EB"), Score.class);
            assertEquals("normalized-codepoint-edit", score.measure());
            assertEquals(2.0 / 3.0, score.value(), 1e-12);
        }
    }

    // --- 3. compare.tokens ---

    @Test
    void t1CmpTok01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("compare.tokens");
            assertTrue(op.path("available").asBoolean());
            assertEquals(TextPair.class.getName(), op.path("inputType").asText());
            assertEquals(Score.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1CmpTok02_oneThirdJaccard() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Score score = h.invokeResultAs("compare.tokens",
                    obj().put("left", "a b").put("right", "b c"), Score.class);
            assertEquals("lexical-set-jaccard", score.measure());
            assertEquals(1.0 / 3.0, score.value(), 1e-12);
        }
    }

    @Test
    void t1CmpTok03_punctuationAndOrderInvariance() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Score score = h.invokeResultAs("compare.tokens",
                    obj().put("left", "Firefox, Mozilla!").put("right", "mozilla firefox"), Score.class);
            assertEquals(1.0, score.value(), 1e-12);
        }
    }

    @Test
    void t1CmpTok04_accentsPreservedAndNfcNormalized() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require("compare.tokens", TextPair.class, Score.class);
            assertEquals(0.0, op.call(new TextPair("cafè càlid", "cafe calid")).value(), 1e-12);
            assertEquals(1.0, op.call(new TextPair("cafè", "cafe\u0300")).value(), 1e-12);
        }
    }

    @Test
    void t1CmpTok05_duplicateTokensIgnored() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Score score = h.invokeResultAs("compare.tokens",
                    obj().put("left", "a a b").put("right", "b a"), Score.class);
            assertEquals(1.0, score.value(), 1e-12);
        }
    }

    // --- 4. compare.e5 ---

    @Test
    void t1CmpE501_unavailableWhenE5Disabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("compare.e5");
            assertFalse(op.path("available").asBoolean());
            assertFalse(op.path("reason").asText().isBlank());
            assertTrue(op.path("family").isNull());
        }
    }

    @Test
    void t1CmpE502_refusedWhenE5Disabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String err = h.expectInvokeError("compare.e5", obj().put("left", "a").put("right", "b"));
            assertFalse(err.isBlank());
        }
        try (var rt = newDirectRuntime(tempDir)) {
            assertThrows(IllegalArgumentException.class,
                    () -> rt.bindings().operations().require("compare.e5", TextPair.class, Score.class));
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1CmpE503_liveMultilingualCosine() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            Score score = h.invokeResultAs("compare.e5",
                    obj().put("left", "Quan arriba el tren?").put("right", "A quina hora surt el tren?"),
                    Score.class);
            assertEquals("e5-qq-cosine", score.measure());
            assertTrue(Double.isFinite(score.value()));
            assertTrue(score.value() >= -1.0001 && score.value() <= 1.0001);
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1CmpE504_liveCrossLingualRankingAndSymmetry() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require("compare.e5", TextPair.class, Score.class);
            Score ab = op.call(new TextPair("delivery deadline", "termini de lliurament"));
            Score ba = op.call(new TextPair("termini de lliurament", "delivery deadline"));
            Score distractor = op.call(new TextPair("delivery deadline", "browser settings"));
            assertEquals(ab.value(), ba.value(), 1e-6);
            assertTrue(ab.value() > distractor.value(),
                    "Expected semantic pair (" + ab.value() + ") > distractor (" + distractor.value() + ")");
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1CmpE505_liveSelfSimilarityNearOne() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            Score score = h.invokeResultAs("compare.e5",
                    obj().put("left", "invoice total").put("right", "invoice total"), Score.class);
            assertEquals("e5-qq-cosine", score.measure());
            assertTrue(Math.abs(score.value() - 1.0) <= 1e-4, "Got " + score.value());
        }
    }

    // --- 5. represent.lexical ---

    @Test
    void t1RepLex01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("represent.lexical");
            assertTrue(op.path("available").asBoolean());
            assertEquals(TextInput.class.getName(), op.path("inputType").asText());
            assertEquals(SparseText.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1RepLex02_deduplicatesAndLowercases() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            SparseText sparse = h.invokeResultAs("represent.lexical",
                    obj().put("text", "Caf\u00e8 caf\u00e8"), SparseText.class);
            assertEquals(List.of("caf\u00e8"), sparse.terms());
        }
    }

    @Test
    void t1RepLex03_lexicographicallySortedDistinctTerms() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            SparseText sparse = h.invokeResultAs("represent.lexical",
                    obj().put("text", "zeta alpha beta alpha 42"), SparseText.class);
            assertEquals(List.of("42", "alpha", "beta", "zeta"), sparse.terms());
        }
    }

    @Test
    void t1RepLex04_directRequireApostropheAndDigits() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require("represent.lexical", TextInput.class, SparseText.class);
            SparseText sparse = op.call(new TextInput("L'hora d'entrega: 09:30, avui!"));
            assertEquals(List.of("09", "30", "avui", "d", "entrega", "hora", "l"), sparse.terms());
        }
    }

    @Test
    void t1RepLex05_nfcNormalizedTokens() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            SparseText sparse = h.invokeResultAs("represent.lexical",
                    obj().put("text", "Cafe\u0301 \u00e9"), SparseText.class);
            assertEquals(List.of("caf\u00e9", "\u00e9"), sparse.terms());
        }
    }

    // --- 6. represent.e5 ---

    @Test
    void t1RepE501_unavailableWhenDisabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("represent.e5");
            assertFalse(op.path("available").asBoolean());
            assertFalse(op.path("reason").asText().isBlank());
        }
    }

    @Test
    void t1RepE502_refusedWhenDisabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            assertFalse(h.expectInvokeError("represent.e5",
                    obj().put("text", "hello").put("role", "QUERY")).isBlank());
        }
        try (var rt = newDirectRuntime(tempDir)) {
            assertThrows(IllegalArgumentException.class,
                    () -> rt.bindings().operations().require("represent.e5", EncodeTextRequest.class, DenseText.class));
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1RepE503_liveQueryVectorShapeAndUnitNorm() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            DenseText dense = h.invokeResultAs("represent.e5",
                    obj().put("text", "obrir navegador").put("role", "QUERY"), DenseText.class);
            assertEquals(E5Role.QUERY, dense.role());
            assertUnitDenseVector(dense);
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1RepE504_livePassagePrefixDiffersFromQuery() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require("represent.e5", EncodeTextRequest.class, DenseText.class);
            DenseText query = op.call(new EncodeTextRequest("obrir navegador", E5Role.QUERY));
            DenseText passage = op.call(new EncodeTextRequest("obrir navegador", E5Role.PASSAGE));
            assertEquals(E5Role.PASSAGE, passage.role());
            assertUnitDenseVector(passage);
            assertTrue(dot(query.values(), passage.values()) < 0.9999,
                    "Expected query: and passage: prefixes to yield distinct embeddings");
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1RepE505_liveMultilingualEnEsCaVectors() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            DenseText en = h.invokeResultAs("represent.e5",
                    obj().put("text", "train schedule").put("role", "QUERY"), DenseText.class);
            DenseText es = h.invokeResultAs("represent.e5",
                    obj().put("text", "horario de trenes").put("role", "QUERY"), DenseText.class);
            DenseText ca = h.invokeResultAs("represent.e5",
                    obj().put("text", "horari de trens").put("role", "QUERY"), DenseText.class);
            assertUnitDenseVector(en);
            assertUnitDenseVector(es);
            assertUnitDenseVector(ca);
            assertTrue(dot(en.values(), es.values()) > 0.7);
            assertTrue(dot(en.values(), ca.values()) > 0.7);
            assertTrue(dot(es.values(), ca.values()) > 0.7);
        }
    }

    // --- 7. retrieve.lexical ---

    @Test
    void t1RetLex01_registeredInRetrieveTextFamily() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("retrieve.lexical");
            assertTrue(op.path("available").asBoolean());
            assertEquals(FAMILY_RETRIEVE_TEXT, op.path("family").asText());
            assertTrue(h.availableFamilyIds(FAMILY_RETRIEVE_TEXT).contains("retrieve.lexical"));
        }
    }

    @Test
    void t1RetLex02_stableTopLimitOrdering() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "firefox").put("limit", 2);
            input.set("collection", arr()
                    .add(candidate("a", "Mozilla Firefox"))
                    .add(candidate("b", "Firefox"))
                    .add(candidate("c", "Notes"))
                    .add(candidate("d", "Firefox")));
            RetrievedResult res = h.invokeResultAs("retrieve.lexical", input, RetrievedResult.class);
            assertEquals(2, res.hits().size());
            assertEquals("b", res.hits().get(0).id());
            assertEquals("lexical-relevance-jaccard", res.hits().get(0).score().measure());
            assertEquals(1.0, res.hits().get(0).score().value(), 1e-12);
            assertEquals("d", res.hits().get(1).id());
            assertEquals(1.0, res.hits().get(1).score().value(), 1e-12);
        }
    }

    @Test
    void t1RetLex03_familyInvokeAutoSelectsWhenE5Disabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "firefox").put("limit", 2);
            input.set("collection", arr()
                    .add(candidate("a", "Mozilla Firefox"))
                    .add(candidate("b", "Firefox")));
            ObjectNode inspection = h.invokeFamilyAndExpectSuccess(FAMILY_RETRIEVE_TEXT, null, input);
            assertEquals("retrieve.lexical", rootCall(inspection).path("operationId").asText());
            RetrievedResult res = E2ESupport.fromJson(rootCall(inspection).get("result"), RetrievedResult.class);
            assertEquals("b", res.hits().get(0).id());
        }
    }

    @Test
    void t1RetLex04_routinePreferredLimitExceedsSize() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine(
                    "UseRetrievePreferred", RetrievalRequest.class, RetrievedResult.class, """
                    return operations().preferred(RetrieveText.class).call(input);
                    """);
            h.restart();
            ObjectNode input = obj().put("query", "firefox").put("limit", 10);
            input.set("collection", arr()
                    .add(candidate("a", "Mozilla Firefox"))
                    .add(candidate("b", "Firefox"))
                    .add(candidate("c", "Notes"))
                    .add(candidate("d", "Firefox")));
            ObjectNode inspection = h.invokeAndExpectSuccess(rid, input);
            RetrievedResult res = E2ESupport.fromJson(rootCall(inspection).get("result"), RetrievedResult.class);
            assertEquals(List.of("b", "d", "a", "c"),
                    res.hits().stream().map(s -> s.id()).toList());
            List<ObjectNode> children = childCalls(inspection, rootCall(inspection).path("callId").asText());
            assertEquals(1, children.size());
            assertEquals("retrieve.lexical", children.get(0).path("operationId").asText());
        }
    }

    @Test
    void t1RetLex05_duplicateDescriptionsDistinctIdsPreserved() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "firefox").put("limit", 2);
            input.set("collection", arr()
                    .add(candidate("id-1", "Firefox"))
                    .add(candidate("id-2", "Firefox")));
            RetrievedResult res = h.invokeResultAs("retrieve.lexical", input, RetrievedResult.class);
            assertEquals(List.of("id-1", "id-2"), res.hits().stream().map(s -> s.id()).toList());
        }
    }

    // --- 8. retrieve.e5 ---

    @Test
    void t1RetE501_unavailableWhenE5Disabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("retrieve.e5");
            assertFalse(op.path("available").asBoolean());
            assertFalse(op.path("reason").asText().isBlank());
            assertFalse(h.availableFamilyIds(FAMILY_RETRIEVE_TEXT).contains("retrieve.e5"));
        }
    }

    @Test
    void t1RetE502_refusedWhenDisabledLexicalStillAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "hello").put("limit", 1);
            input.set("collection", arr().add(candidate("c1", "world")));
            assertFalse(h.expectInvokeError("retrieve.e5", input).isBlank());
            assertTrue(h.findOperation("retrieve.lexical").path("available").asBoolean());
        }
        try (var rt = newDirectRuntime(tempDir)) {
            assertThrows(IllegalArgumentException.class,
                    () -> rt.bindings().operations().require("retrieve.e5", RetrieveText.class));
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1RetE503_liveMultilingualRetrieval() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "termini de lliurament").put("limit", 2);
            input.set("collection", arr()
                    .add(candidate("p1", "fecha l\u00edmite de entrega"))
                    .add(candidate("p2", "configuraci\u00f3n del navegador")));
            RetrievedResult res = h.invokeResultAs("retrieve.e5", input, RetrievedResult.class);
            assertEquals(2, res.hits().size());
            assertEquals("p1", res.hits().get(0).id());
            assertEquals("e5-qp-cosine", res.hits().get(0).score().measure());
            assertTrue(res.hits().get(0).score().value() > res.hits().get(1).score().value());
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1RetE504_liveExplicitOverrideIgnoresPreference() throws Exception {
        seedLocalE5Enabled(tempDir);
        seedFamilyPreferences(tempDir, Map.of(FAMILY_RETRIEVE_TEXT, "retrieve.lexical"));
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "termini de lliurament").put("limit", 1);
            input.set("collection", arr().add(candidate("p1", "fecha l\u00edmite de entrega")));
            ObjectNode inspection = h.invokeFamilyAndExpectSuccess(FAMILY_RETRIEVE_TEXT, "retrieve.e5", input);
            assertEquals("retrieve.e5", rootCall(inspection).path("operationId").asText());
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1RetE505_livePreferredViaFamilyPreferences() throws Exception {
        seedLocalE5Enabled(tempDir);
        seedFamilyPreferences(tempDir, Map.of(FAMILY_RETRIEVE_TEXT, "retrieve.e5"));
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveFamilyRoutine("PrefRetrieve", RetrieveText.class, """
                    return operations().preferred(RetrieveText.class).call(input);
                    """);
            h.restart();
            ObjectNode input = obj().put("query", "train").put("limit", 1);
            input.set("collection", arr().add(candidate("p1", "railway schedule")));
            ObjectNode inspection = h.invokeAndExpectSuccess(rid, input);
            List<ObjectNode> children = childCalls(inspection, rootCall(inspection).path("callId").asText());
            assertEquals("retrieve.e5", children.get(0).path("operationId").asText());
        }
    }

    // --- 9. rank.lexical ---

    @Test
    void t1RnkLex01_registeredInRankTextFamily() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("rank.lexical");
            assertTrue(op.path("available").asBoolean());
            assertEquals(FAMILY_RANK_TEXT, op.path("family").asText());
            assertTrue(h.availableFamilyIds(FAMILY_RANK_TEXT).contains("rank.lexical"));
        }
    }

    @Test
    void t1RnkLex02_fullDescendingRankingWithStableTies() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "firefox");
            input.set("candidates", arr()
                    .add(candidate("a", "Mozilla Firefox"))
                    .add(candidate("b", "Firefox"))
                    .add(candidate("c", "Notes"))
                    .add(candidate("d", "Firefox")));
            RankedResult res = h.invokeResultAs("rank.lexical", input, RankedResult.class);
            assertEquals(List.of("b", "d", "a", "c"), res.items().stream().map(s -> s.id()).toList());
            assertEquals(1.0, res.items().get(0).score().value(), 1e-12);
            assertEquals(0.5, res.items().get(2).score().value(), 1e-12);
            assertEquals(0.0, res.items().get(3).score().value(), 1e-12);
        }
    }

    @Test
    void t1RnkLex03_familyInvokeAutoSelects() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "firefox");
            input.set("candidates", arr().add(candidate("a", "Firefox")));
            ObjectNode inspection = h.invokeFamilyAndExpectSuccess(FAMILY_RANK_TEXT, null, input);
            assertEquals("rank.lexical", rootCall(inspection).path("operationId").asText());
        }
    }

    @Test
    void t1RnkLex04_directPreferredIgnoresAliases() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var ranker = rt.bindings().operations().preferred(RankText.class);
            RankedResult res = ranker.call(new SelectionRequest("fx", List.of(
                    new TextCandidate("a", "Notes", List.of("fx")),
                    new TextCandidate("b", "fx", List.of()))));
            assertEquals("b", res.items().get(0).id());
            assertEquals(1.0, res.items().get(0).score().value(), 1e-12);
            assertEquals(0.0, res.items().get(1).score().value(), 1e-12);
        }
    }

    @Test
    void t1RnkLex05_multiWordJaccardOrder() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "caf\u00e8 llet");
            input.set("candidates", arr()
                    .add(candidate("c1", "caf\u00e8"))
                    .add(candidate("c2", "llet sucre"))
                    .add(candidate("c3", "caf\u00e8 amb llet")));
            RankedResult res = h.invokeResultAs("rank.lexical", input, RankedResult.class);
            assertEquals(List.of("c3", "c1", "c2"), res.items().stream().map(s -> s.id()).toList());
            assertEquals(2.0 / 3.0, res.items().get(0).score().value(), 1e-12);
            assertEquals(1.0 / 2.0, res.items().get(1).score().value(), 1e-12);
            assertEquals(1.0 / 3.0, res.items().get(2).score().value(), 1e-12);
        }
    }

    // --- 10. rank.e5 ---

    @Test
    void t1RnkE501_unavailableWhenE5Disabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("rank.e5");
            assertFalse(op.path("available").asBoolean());
            assertFalse(op.path("reason").asText().isBlank());
            assertFalse(h.availableFamilyIds(FAMILY_RANK_TEXT).contains("rank.e5"));
        }
    }

    @Test
    void t1RnkE502_refusedWhenDisabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "hello");
            input.set("candidates", arr().add(candidate("a", "world")));
            assertFalse(h.expectInvokeError("rank.e5", input).isBlank());
            assertTrue(h.findOperation("rank.lexical").path("available").asBoolean());
        }
        try (var rt = newDirectRuntime(tempDir)) {
            assertThrows(IllegalArgumentException.class,
                    () -> rt.bindings().operations().require("rank.e5", RankText.class));
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1RnkE503_liveSemanticRanking() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "horari de trens");
            input.set("candidates", arr()
                    .add(candidate("c1", "El tren surt a les vuit"))
                    .add(candidate("c2", "Recepta de paella"))
                    .add(candidate("c3", "Horari d'autobusos")));
            RankedResult res = h.invokeResultAs("rank.e5", input, RankedResult.class);
            assertEquals(3, res.items().size());
            assertEquals("e5-qp-cosine", res.items().get(0).score().measure());
            List<String> order = res.items().stream().map(s -> s.id()).toList();
            assertTrue(order.indexOf("c1") < order.indexOf("c2"), "Train passage must rank ahead of paella recipe");
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1RnkE504_liveExplicitOverride() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "train");
            input.set("candidates", arr().add(candidate("c1", "locomotive")).add(candidate("c2", "banana")));
            ObjectNode inspection = h.invokeFamilyAndExpectSuccess(FAMILY_RANK_TEXT, "rank.e5", input);
            assertEquals("rank.e5", rootCall(inspection).path("operationId").asText());
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1RnkE505_livePreferredMatchesRetrieveOrder() throws Exception {
        seedLocalE5Enabled(tempDir);
        seedFamilyPreferences(tempDir, Map.of(FAMILY_RANK_TEXT, "rank.e5"));
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode rankIn = obj().put("query", "delivery deadline");
            rankIn.set("candidates", arr()
                    .add(candidate("a", "termini de lliurament"))
                    .add(candidate("b", "soup recipe")));
            RankedResult ranked = E2ESupport.fromJson(
                    h.invokeFamilyResult(FAMILY_RANK_TEXT, null, rankIn), RankedResult.class);
            ObjectNode retIn = obj().put("query", "delivery deadline").put("limit", 2);
            retIn.set("collection", rankIn.get("candidates"));
            RetrievedResult retrieved = h.invokeResultAs("retrieve.e5", retIn, RetrievedResult.class);
            assertEquals(ranked.items(), retrieved.hits());
        }
    }

    // --- 11. retrieve.prepared.lexical ---

    @Test
    void t1PreLex01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("retrieve.prepared.lexical");
            assertTrue(op.path("available").asBoolean());
            assertEquals(SparseRetrievalRequest.class.getName(), op.path("inputType").asText());
            assertEquals(RetrievedResult.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1PreLex02_matchesRawRetrieveLexical() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("limit", 2);
            input.set("query", obj().set("terms", arr().add("firefox")));
            input.set("collection", arr()
                    .add(obj().put("id", "a").set("representation", obj().set("terms", arr().add("firefox").add("mozilla"))))
                    .add(obj().put("id", "b").set("representation", obj().set("terms", arr().add("firefox"))))
                    .add(obj().put("id", "c").set("representation", obj().set("terms", arr().add("notes"))))
                    .add(obj().put("id", "d").set("representation", obj().set("terms", arr().add("firefox")))));
            RetrievedResult res = h.invokeResultAs("retrieve.prepared.lexical", input, RetrievedResult.class);
            assertEquals(List.of("b", "d"), res.hits().stream().map(s -> s.id()).toList());
            assertEquals(1.0, res.hits().get(0).score().value(), 1e-12);
        }
    }

    @Test
    void t1PreLex03_directRepresentPlusPreparedMatchesRaw() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var rep = rt.bindings().operations().require("represent.lexical", TextInput.class, SparseText.class);
            var prep = rt.bindings().operations().require(
                    "retrieve.prepared.lexical", SparseRetrievalRequest.class, RetrievedResult.class);
            var raw = rt.bindings().operations().require("retrieve.lexical", RetrieveText.class);

            String query = "cafè amb llet";
            List<TextCandidate> rawCands = List.of(
                    new TextCandidate("1", "cafè", List.of()),
                    new TextCandidate("2", "llet i sucre", List.of()),
                    new TextCandidate("3", "cafè amb llet calenta", List.of()),
                    new TextCandidate("4", "aigua", List.of()),
                    new TextCandidate("5", "amb llet", List.of()));
            List<PreparedCandidate<SparseText>> prepCands = new java.util.ArrayList<>();
            for (TextCandidate c : rawCands) {
                prepCands.add(new PreparedCandidate<>(c.id(), rep.call(new TextInput(c.text()))));
            }
            RetrievedResult prepRes = prep.call(new SparseRetrievalRequest(
                    rep.call(new TextInput(query)), prepCands, 5));
            RetrievedResult rawRes = raw.call(new RetrievalRequest(query, rawCands, 5));
            assertEquals(rawRes, prepRes);
        }
    }

    @Test
    void t1PreLex04_limitGreaterThanSizeIncludesZeroScores() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("limit", 10);
            input.set("query", obj().set("terms", arr().add("firefox")));
            input.set("collection", arr()
                    .add(obj().put("id", "a").set("representation", obj().set("terms", arr().add("firefox"))))
                    .add(obj().put("id", "b").set("representation", obj().set("terms", arr().add("notes"))))
                    .add(obj().put("id", "c").set("representation", obj().set("terms", arr().add("browser").add("firefox")))));
            RetrievedResult res = h.invokeResultAs("retrieve.prepared.lexical", input, RetrievedResult.class);
            assertEquals(List.of("a", "c", "b"), res.hits().stream().map(s -> s.id()).toList());
            assertEquals(0.0, res.hits().get(2).score().value(), 1e-12);
        }
    }

    @Test
    void t1PreLex05_limitZeroReturnsEmptyHits() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("limit", 0);
            input.set("query", obj().set("terms", arr().add("firefox")));
            input.set("collection", arr()
                    .add(obj().put("id", "a").set("representation", obj().set("terms", arr().add("firefox")))));
            RetrievedResult res = h.invokeResultAs("retrieve.prepared.lexical", input, RetrievedResult.class);
            assertTrue(res.hits().isEmpty());
        }
    }

    // --- 12. retrieve.prepared.e5 ---

    @Test
    void t1PreE501_availableEvenWithE5Disabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("retrieve.prepared.e5");
            assertTrue(op.path("available").asBoolean(),
                    "retrieve.prepared.e5 must remain available on CPU-only offline runtime");
            assertEquals(DenseRetrievalRequest.class.getName(), op.path("inputType").asText());
            assertEquals(RetrievedResult.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1PreE502_syntheticDenseVectorsOfflineWithE5Disabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            DenseText q = syntheticDenseText(E5Role.QUERY, 1.0);
            DenseText p1 = syntheticDenseText(E5Role.PASSAGE, 0.0, 1.0);
            DenseText p2 = syntheticDenseText(E5Role.PASSAGE, 1.0);
            DenseText p3 = syntheticDenseText(E5Role.PASSAGE, 0.6, 0.8);
            DenseRetrievalRequest req = new DenseRetrievalRequest(q, List.of(
                    new PreparedCandidate<>("p1", p1),
                    new PreparedCandidate<>("p2", p2),
                    new PreparedCandidate<>("p3", p3)), 2);
            RetrievedResult res = h.invokeResultAs("retrieve.prepared.e5", toJson(req), RetrievedResult.class);
            assertEquals(2, res.hits().size());
            assertEquals("p2", res.hits().get(0).id());
            assertEquals("e5-qp-cosine", res.hits().get(0).score().measure());
            assertEquals(1.0, res.hits().get(0).score().value(), 1e-6);
            assertEquals("p3", res.hits().get(1).id());
            assertEquals(0.6, res.hits().get(1).score().value(), 1e-6);
        }
    }

    @Test
    void t1PreE503_directRequireOfflineWithE5Disabled() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require(
                    "retrieve.prepared.e5", DenseRetrievalRequest.class, RetrievedResult.class);
            DenseText q = syntheticDenseText(E5Role.QUERY, 1.0);
            DenseText p = syntheticDenseText(E5Role.PASSAGE, 1.0);
            RetrievedResult res = op.call(new DenseRetrievalRequest(q, List.of(new PreparedCandidate<>("p1", p)), 1));
            assertEquals(1, res.hits().size());
            assertEquals("p1", res.hits().get(0).id());
        }
    }

    @Test
    void t1PreE504_tiesPreserveInputOrder() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            DenseText q = syntheticDenseText(E5Role.QUERY, 1.0);
            DenseText pSame = syntheticDenseText(E5Role.PASSAGE, 0.8, 0.6);
            DenseRetrievalRequest req = new DenseRetrievalRequest(q, List.of(
                    new PreparedCandidate<>("z", pSame),
                    new PreparedCandidate<>("a", pSame)), 2);
            RetrievedResult res = h.invokeResultAs("retrieve.prepared.e5", toJson(req), RetrievedResult.class);
            assertEquals(List.of("z", "a"), res.hits().stream().map(s -> s.id()).toList());
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1PreE505_liveRepresentVectorsMatchRetrieveE5() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var rt = newDirectRuntime(tempDir)) {
            var rep = rt.bindings().operations().require("represent.e5", EncodeTextRequest.class, DenseText.class);
            var prep = rt.bindings().operations().require(
                    "retrieve.prepared.e5", DenseRetrievalRequest.class, RetrievedResult.class);
            var raw = rt.bindings().operations().require("retrieve.e5", RetrieveText.class);

            String query = "horari de trens";
            List<TextCandidate> cands = List.of(
                    new TextCandidate("a", "El tren surt a les vuit.", List.of()),
                    new TextCandidate("b", "Recepta de paella valenciana.", List.of()));
            DenseText qVec = rep.call(new EncodeTextRequest(query, E5Role.QUERY));
            List<PreparedCandidate<DenseText>> pCands = List.of(
                    new PreparedCandidate<>("a", rep.call(new EncodeTextRequest(cands.get(0).text(), E5Role.PASSAGE))),
                    new PreparedCandidate<>("b", rep.call(new EncodeTextRequest(cands.get(1).text(), E5Role.PASSAGE))));
            RetrievedResult prepRes = prep.call(new DenseRetrievalRequest(qVec, pCands, 2));
            RetrievedResult rawRes = raw.call(new RetrievalRequest(query, cands, 2));
            assertEquals(rawRes.hits().get(0).id(), prepRes.hits().get(0).id());
            assertEquals(rawRes.hits().get(0).score().value(), prepRes.hits().get(0).score().value(), 1e-5);
            assertEquals(rawRes.hits().get(1).score().value(), prepRes.hits().get(1).score().value(), 1e-5);
        }
    }

    // --- 13. choose.alias ---

    @Test
    void t1ChsAls01_registeredInChooseTextFamily() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("choose.alias");
            assertTrue(op.path("available").asBoolean());
            assertEquals(FAMILY_CHOOSE_TEXT, op.path("family").asText());
            assertTrue(h.availableFamilyIds(FAMILY_CHOOSE_TEXT).contains("choose.alias"));
        }
    }

    @Test
    void t1ChsAls02_selectsExactAliasId() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "firefox");
            input.set("candidates", arr().add(candidate("app-17", "Mozilla Firefox", "Firefox")));
            ChoiceResult res = h.invokeResultAs("choose.alias", input, ChoiceResult.class);
            assertEquals(Optional.of("app-17"), res.selectedId());
        }
    }

    @Test
    void t1ChsAls03_familyInvokeAutoSelectsWhenRankedUnconfigured() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "firefox");
            input.set("candidates", arr().add(candidate("app-17", "Mozilla Firefox", "Firefox")));
            ObjectNode inspection = h.invokeFamilyAndExpectSuccess(FAMILY_CHOOSE_TEXT, null, input);
            assertEquals("choose.alias", rootCall(inspection).path("operationId").asText());
        }
    }

    @Test
    void t1ChsAls04_directPreferredWholeStringNfcCaseMatch() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var chooser = rt.bindings().operations().preferred(ChooseText.class);
            ChoiceResult res = chooser.call(new SelectionRequest("  CAF\u00c9 ",
                    List.of(new TextCandidate("c1", "Bar", List.of("cafe\u0301")))));
            assertEquals(Optional.of("c1"), res.selectedId());
        }
    }

    @Test
    void t1ChsAls05_matchesCandidateTextWithEmptyAliases() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "notes");
            input.set("candidates", arr().add(candidate("n1", "Notes")));
            ChoiceResult res = h.invokeResultAs("choose.alias", input, ChoiceResult.class);
            assertEquals(Optional.of("n1"), res.selectedId());
        }
    }

    // --- 14. choose.ranked.lexical ---

    @Test
    void t1ChsRlx01_unavailableWhenUnconfigured() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("choose.ranked.lexical");
            assertFalse(op.path("available").asBoolean());
            assertFalse(op.path("reason").asText().isBlank());
            assertFalse(h.availableFamilyIds(FAMILY_CHOOSE_TEXT).contains("choose.ranked.lexical"));
        }
    }

    @Test
    void t1ChsRlx02_becomesAvailableAfterSettingsSaveAndRestart() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode saved = h.saveSettings("choose.ranked.lexical",
                    E2ESupport.rankedChoiceConfig(0.5, 0.2));
            assertTrue(saved.path("restartRequired").asBoolean());
            assertEquals(0, saved.path("problems").size());
            h.restart();
            assertTrue(h.findOperation("choose.ranked.lexical").path("available").asBoolean());
            assertTrue(h.availableFamilyIds(FAMILY_CHOOSE_TEXT).contains("choose.ranked.lexical"));
        }
    }

    @Test
    void t1ChsRlx03_rankedChoiceObservesNestedRankLexicalCall() throws Exception {
        seedRankedLexical(tempDir, 0.5, 0.2);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "firefox browser");
            input.set("candidates", arr()
                    .add(candidate("c1", "Firefox web browser"))
                    .add(candidate("c2", "Notes")));
            ObjectNode inspection = h.invokeAndExpectSuccess("choose.ranked.lexical", input);
            ChoiceResult res = E2ESupport.fromJson(rootCall(inspection).get("result"), ChoiceResult.class);
            assertEquals(Optional.of("c1"), res.selectedId());
            String rootId = rootCall(inspection).path("callId").asText();
            List<ObjectNode> children = childCalls(inspection, rootId);
            assertTrue(children.stream().anyMatch(c -> "rank.lexical".equals(c.path("operationId").asText())),
                    "Expected nested rank.lexical call in execution.inspect, got: " + inspection);
        }
    }

    @Test
    void t1ChsRlx04_exactAliasResolvesWithoutLead() throws Exception {
        seedRankedLexical(tempDir, 0.5, 0.2);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "fx");
            input.set("candidates", arr()
                    .add(candidate("c1", "Browser", "fx"))
                    .add(candidate("c2", "fx utility")));
            ChoiceResult res = h.invokeResultAs("choose.ranked.lexical", input, ChoiceResult.class);
            assertEquals(Optional.of("c1"), res.selectedId());
        }
    }

    @Test
    void t1ChsRlx05_singleCandidateChecksMinimumOnly() throws Exception {
        seedRankedLexical(tempDir, 0.5, 0.2);
        seedFamilyPreferences(tempDir, Map.of(FAMILY_CHOOSE_TEXT, "choose.ranked.lexical"));
        try (var rt = newDirectRuntime(tempDir)) {
            var chooser = rt.bindings().operations().preferred(ChooseText.class);
            ChoiceResult res = chooser.call(new SelectionRequest("firefox browser",
                    List.of(new TextCandidate("c1", "firefox browser", List.of()))));
            assertEquals(Optional.of("c1"), res.selectedId());
        }
    }

    // --- 15. choose.ranked.e5 ---

    @Test
    void t1ChsRe501_unavailableByDefault() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("choose.ranked.e5");
            assertFalse(op.path("available").asBoolean());
            assertFalse(op.path("reason").asText().isBlank());
            assertFalse(h.availableFamilyIds(FAMILY_CHOOSE_TEXT).contains("choose.ranked.e5"));
        }
    }

    @Test
    void t1ChsRe502_unavailableUnlessBothE5AndPolicyConfigured() throws Exception {
        seedRankedE5(tempDir, 0.5, 0.05);
        try (var h = CoreHarness.start(tempDir)) {
            assertFalse(h.findOperation("choose.ranked.e5").path("available").asBoolean(),
                    "Policy alone without E5 must leave choose.ranked.e5 unavailable");
        }
    }

    @Test
    void t1ChsRe503_refusedWhenUnavailableNoFallback() throws Exception {
        seedRankedE5(tempDir, 0.5, 0.05);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "firefox");
            input.set("candidates", arr().add(candidate("c1", "Firefox", "firefox")));
            assertFalse(h.expectInvokeError("choose.ranked.e5", input).isBlank());
        }
        try (var rt = newDirectRuntime(tempDir)) {
            assertThrows(IllegalArgumentException.class,
                    () -> rt.bindings().operations().require("choose.ranked.e5", ChooseText.class));
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1ChsRe504_liveRankedE5ObservesNestedRankE5() throws Exception {
        seedLocalE5Enabled(tempDir);
        seedRankedE5(tempDir, 0.5, 0.02);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "termini de lliurament");
            input.set("candidates", arr()
                    .add(candidate("p1", "fecha l\u00edmite de entrega"))
                    .add(candidate("p2", "configuraci\u00f3n del navegador")));
            ObjectNode inspection = h.invokeAndExpectSuccess("choose.ranked.e5", input);
            ChoiceResult res = E2ESupport.fromJson(rootCall(inspection).get("result"), ChoiceResult.class);
            assertEquals(Optional.of("p1"), res.selectedId());
            String rootId = rootCall(inspection).path("callId").asText();
            assertTrue(childCalls(inspection, rootId).stream()
                    .anyMatch(c -> "rank.e5".equals(c.path("operationId").asText())));
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t1ChsRe505_livePreferredAliasAndRanked() throws Exception {
        seedLocalE5Enabled(tempDir);
        seedRankedE5(tempDir, 0.5, 0.02);
        seedFamilyPreferences(tempDir, Map.of(FAMILY_CHOOSE_TEXT, "choose.ranked.e5"));
        try (var rt = newDirectRuntime(tempDir)) {
            var chooser = rt.bindings().operations().preferred(ChooseText.class);
            ChoiceResult res = chooser.call(new SelectionRequest("fx",
                    List.of(new TextCandidate("c1", "Mozilla Firefox", List.of("fx")),
                            new TextCandidate("c2", "Notes", List.of()))));
            assertEquals(Optional.of("c1"), res.selectedId());
        }
    }

    // --- 16. choose.criterion.qwen ---

    @Test
    void t1ChsQwn01_unavailableWhenQwenDisabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("choose.criterion.qwen");
            assertFalse(op.path("available").asBoolean());
            assertFalse(op.path("reason").asText().isBlank());
            assertTrue(op.path("family").isNull());
        }
    }

    @Test
    void t1ChsQwn02_refusedWhenQwenDisabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("criterion", "before 09:00");
            input.set("candidates", arr().add(candidate("t1", "08:00")));
            assertFalse(h.expectInvokeError("choose.criterion.qwen", input).isBlank());
        }
        try (var rt = newDirectRuntime(tempDir)) {
            assertThrows(IllegalArgumentException.class,
                    () -> rt.bindings().operations().require(
                            "choose.criterion.qwen", CriterionChoiceRequest.class, ChoiceResult.class));
        }
    }

    @Test
    void t1ChsQwn03_enabledEmptyCandidatesShortCircuitsOffline() throws Exception {
        seedPlaceholderQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            assertTrue(h.findOperation("choose.criterion.qwen").path("available").asBoolean());
            ObjectNode input = obj().put("criterion", "before 09:00");
            input.set("candidates", arr());
            ChoiceResult res = h.invokeResultAs("choose.criterion.qwen", input, ChoiceResult.class);
            assertEquals(Optional.empty(), res.selectedId());
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t1ChsQwn04_liveCriterionChoiceMapsOriginalIds() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("criterion", "Which train departs before 09:00?");
            input.set("candidates", arr()
                    .add(candidate("trip-42", "11:00 departure"))
                    .add(candidate("trip-17", "08:00 departure")));
            ChoiceResult res = h.invokeResultAs("choose.criterion.qwen", input, ChoiceResult.class);
            assertTrue(res.selectedId().isEmpty()
                    || Set.of("trip-42", "trip-17").contains(res.selectedId().get()),
                    "Must map back to caller ID or empty, got: " + res);
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t1ChsQwn05_liveDirectRequireValidChoice() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require(
                    "choose.criterion.qwen", CriterionChoiceRequest.class, ChoiceResult.class);
            ChoiceResult res = op.call(new CriterionChoiceRequest(
                    "Which option mentions morning?",
                    List.of(new TextCandidate("morning-slot", "08:30 morning appointment", List.of()),
                            new TextCandidate("evening-slot", "20:00 evening appointment", List.of()))));
            assertTrue(res.selectedId().isEmpty()
                    || Set.of("morning-slot", "evening-slot").contains(res.selectedId().get()));
        }
    }

    // --- 17. judge.text-condition ---

    @Test
    void t1JdgTxt01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("judge.text-condition");
            assertTrue(op.path("available").asBoolean());
            assertEquals(JudgeRequest.class.getName(), op.path("inputType").asText());
            assertEquals(Judgment.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1JdgTxt02_containsLiteralUtf16Range() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("evidence", "x a.b y");
            input.set("criterion", obj().put("mode", "CONTAINS_LITERAL").put("expression", "a.b").put("ignoreCase", false));
            Judgment j = h.invokeResultAs("judge.text-condition", input, Judgment.class);
            assertTrue(j.satisfied());
            assertEquals(2, j.match().orElseThrow().startInclusive());
            assertEquals(5, j.match().orElseThrow().endExclusive());
        }
    }

    @Test
    void t1JdgTxt03_matchesRegexWholeString() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("evidence", "ABC-123");
            input.set("criterion", obj().put("mode", "MATCHES_REGEX").put("expression", "[A-Z]{3}-[0-9]{3}").put("ignoreCase", false));
            Judgment j = h.invokeResultAs("judge.text-condition", input, Judgment.class);
            assertTrue(j.satisfied());
            assertEquals(0, j.match().orElseThrow().startInclusive());
            assertEquals(7, j.match().orElseThrow().endExclusive());
        }
    }

    @Test
    void t1JdgTxt04_directRequireUnicodeCaseInsensitive() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require("judge.text-condition", JudgeRequest.class, Judgment.class);
            Judgment j = op.call(new JudgeRequest("EL CAF\u00c9 est\u00e0 calent",
                    new TextCriterion(TextCriterionMode.CONTAINS_REGEX, "caf\u00e9", true)));
            assertTrue(j.satisfied());
            assertEquals(3, j.match().orElseThrow().startInclusive());
            assertEquals(7, j.match().orElseThrow().endExclusive());
        }
    }

    @Test
    void t1JdgTxt05_unsatisfiedReturnsEmptyMatch() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("evidence", "Service runs on Monday.");
            input.set("criterion", obj().put("mode", "CONTAINS_LITERAL").put("expression", "Sunday").put("ignoreCase", false));
            Judgment j = h.invokeResultAs("judge.text-condition", input, Judgment.class);
            assertFalse(j.satisfied());
            assertEquals(Optional.empty(), j.match());
        }
    }

    // --- 18. judge.support.qwen ---

    @Test
    void t1JdgQwn01_unavailableWhenQwenDisabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("judge.support.qwen");
            assertFalse(op.path("available").asBoolean());
            assertFalse(op.path("reason").asText().isBlank());
            assertTrue(op.path("family").isNull());
        }
    }

    @Test
    void t1JdgQwn02_refusedWhenQwenDisabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            assertFalse(h.expectInvokeError("judge.support.qwen",
                    obj().put("evidence", "a").put("claim", "b")).isBlank());
        }
        try (var rt = newDirectRuntime(tempDir)) {
            assertThrows(IllegalArgumentException.class,
                    () -> rt.bindings().operations().require(
                            "judge.support.qwen", EvidenceClaim.class, EvidenceVerdict.class));
        }
    }

    @Test
    void t1JdgQwn03_enabledBlankEvidenceShortCircuitsOffline() throws Exception {
        seedPlaceholderQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            assertTrue(h.findOperation("judge.support.qwen").path("available").asBoolean());
            EvidenceVerdict verdict = h.invokeResultAs("judge.support.qwen",
                    obj().put("evidence", "   \n\t ").put("claim", "Service A runs on Sunday."),
                    EvidenceVerdict.class);
            assertEquals(EvidenceVerdict.UNDETERMINED, verdict);
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t1JdgQwn04_liveSupportVerdictIsValidEnum() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            EvidenceVerdict verdict = h.invokeResultAs("judge.support.qwen",
                    obj().put("evidence", "Service A runs every Sunday from 09:00 to 13:00.")
                            .put("claim", "Service A operates on Sunday."),
                    EvidenceVerdict.class);
            assertNotNull(verdict);
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t1JdgQwn05_liveDirectRequireValidEnum() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require(
                    "judge.support.qwen", EvidenceClaim.class, EvidenceVerdict.class);
            EvidenceVerdict verdict = op.call(new EvidenceClaim(
                    "The office is closed on weekends.", "The office is open on Sunday."));
            assertNotNull(verdict);
        }
    }

    // =========================================================================
    // T1.B Text Transformation (7 x 5 = 35)
    // =========================================================================

    // --- 19. text.extract.regex ---

    @Test
    void t1ExtReg01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("text.extract.regex");
            assertTrue(op.path("available").asBoolean());
            assertEquals(PatternExtractionRequest.class.getName(), op.path("inputType").asText());
            assertEquals(EvidenceResult.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1ExtReg02_captureGroupOneExactSpan() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("regex", "Due: ([0-9-]+)").put("captureGroup", 1).put("maxMatches", 4);
            input.set("sources", arr().add(textPart("note-1", "Due: 2026-12-01. Cost: EUR 50.")));
            EvidenceResult res = h.invokeResultAs("text.extract.regex", input, EvidenceResult.class);
            assertEquals(List.of(new TextSpan("note-1", 5, 15, "2026-12-01")), res.spans());
        }
    }

    @Test
    void t1ExtReg03_stopsAtMaxMatchesAcrossParts() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("regex", "A-[0-9]").put("captureGroup", 0).put("maxMatches", 2);
            input.set("sources", arr()
                    .add(textPart("p1", "A-1 A-2"))
                    .add(textPart("p2", "A-3")));
            EvidenceResult res = h.invokeResultAs("text.extract.regex", input, EvidenceResult.class);
            assertEquals(List.of(
                    new TextSpan("p1", 0, 3, "A-1"),
                    new TextSpan("p1", 4, 7, "A-2")), res.spans());
        }
    }

    @Test
    void t1ExtReg04_directRequirePartOrderAndSubstringInvariant() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require(
                    "text.extract.regex", PatternExtractionRequest.class, EvidenceResult.class);
            List<TextPart> parts = List.of(
                    new TextPart("s1", "ID-10 and ID-20"),
                    new TextPart("s2", "ID-30"));
            EvidenceResult res = op.call(new PatternExtractionRequest(parts, "ID-([0-9]+)", 1, 5));
            assertEquals(3, res.spans().size());
            Map<String, String> byId = Map.of("s1", parts.get(0).text(), "s2", parts.get(1).text());
            for (TextSpan span : res.spans()) {
                assertEquals(byId.get(span.sourceId()).substring(span.start(), span.end()), span.text());
            }
        }
    }

    @Test
    void t1ExtReg05_nonMatchingReturnsEmptySpans() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("regex", "XYZ").put("captureGroup", 0).put("maxMatches", 5);
            input.set("sources", arr().add(textPart("s1", "hello world")));
            EvidenceResult res = h.invokeResultAs("text.extract.regex", input, EvidenceResult.class);
            assertTrue(res.spans().isEmpty());
        }
    }

    // --- 20. text.extract.literal ---

    @Test
    void t1ExtLit01_registeredInExtractEvidenceFamily() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("text.extract.literal");
            assertTrue(op.path("available").asBoolean());
            assertEquals(FAMILY_EXTRACT_EVIDENCE, op.path("family").asText());
            assertTrue(h.availableFamilyIds(FAMILY_EXTRACT_EVIDENCE).contains("text.extract.literal"));
        }
    }

    @Test
    void t1ExtLit02_unicodeCaseInsensitiveAccentExact() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String text = "El CAF\u00c9 costa 2 EUR; caf\u00e8? No, caf\u00e9.";
            ObjectNode input = obj().put("criterion", "caf\u00e9").put("maxMatches", 5);
            input.set("sources", arr().add(textPart("s1", text)));
            EvidenceResult res = h.invokeResultAs("text.extract.literal", input, EvidenceResult.class);
            assertEquals(List.of(
                    new TextSpan("s1", 3, 7, "CAF\u00c9"),
                    new TextSpan("s1", 31, 35, "caf\u00e9")), res.spans());
        }
    }

    @Test
    void t1ExtLit03_familyInvokeAutoSelectsWhenQwenDisabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("criterion", "caf\u00e9").put("maxMatches", 2);
            input.set("sources", arr().add(textPart("s1", "Un caf\u00e9")));
            ObjectNode inspection = h.invokeFamilyAndExpectSuccess(FAMILY_EXTRACT_EVIDENCE, null, input);
            assertEquals("text.extract.literal", rootCall(inspection).path("operationId").asText());
        }
    }

    @Test
    void t1ExtLit04_routinePreferredAcrossTwoParts() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine(
                    "UseExtractPreferred", EvidenceRequest.class, EvidenceResult.class, """
                    return operations().preferred(ExtractEvidence.class).call(input);
                    """);
            h.restart();
            ObjectNode input = obj().put("criterion", "sla").put("maxMatches", 2);
            input.set("sources", arr()
                    .add(textPart("s1", "SLA clause 1"))
                    .add(textPart("s2", "sla clause 2 and SLA 3")));
            ObjectNode inspection = h.invokeAndExpectSuccess(rid, input);
            EvidenceResult res = E2ESupport.fromJson(rootCall(inspection).get("result"), EvidenceResult.class);
            assertEquals(2, res.spans().size());
            assertEquals("s1", res.spans().get(0).sourceId());
            assertEquals("s2", res.spans().get(1).sourceId());
            assertEquals("text.extract.literal",
                    childCalls(inspection, rootCall(inspection).path("callId").asText())
                            .get(0).path("operationId").asText());
        }
    }

    @Test
    void t1ExtLit05_regexMetacharactersQuotedLiterally() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("criterion", "a.b").put("maxMatches", 5);
            input.set("sources", arr().add(textPart("s1", "axb and a.b")));
            EvidenceResult res = h.invokeResultAs("text.extract.literal", input, EvidenceResult.class);
            assertEquals(List.of(new TextSpan("s1", 8, 11, "a.b")), res.spans());
        }
    }

    // --- 21. text.extract.qwen ---

    @Test
    void t1ExtQwn01_unavailableWhenQwenDisabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("text.extract.qwen");
            assertFalse(op.path("available").asBoolean());
            assertFalse(op.path("reason").asText().isBlank());
            assertFalse(h.availableFamilyIds(FAMILY_EXTRACT_EVIDENCE).contains("text.extract.qwen"));
        }
    }

    @Test
    void t1ExtQwn02_refusedWhenDisabledLiteralUnaffected() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("criterion", "due").put("maxMatches", 1);
            input.set("sources", arr().add(textPart("s1", "Due tomorrow")));
            assertFalse(h.expectInvokeError("text.extract.qwen", input).isBlank());
            assertTrue(h.findOperation("text.extract.literal").path("available").asBoolean());
        }
        try (var rt = newDirectRuntime(tempDir)) {
            assertThrows(IllegalArgumentException.class,
                    () -> rt.bindings().operations().require("text.extract.qwen", ExtractEvidence.class));
        }
    }

    @Test
    void t1ExtQwn03_enabledEmptySourcesShortCircuitsOffline() throws Exception {
        seedPlaceholderQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("criterion", "delivery").put("maxMatches", 3);
            input.set("sources", arr());
            EvidenceResult res = h.invokeResultAs("text.extract.qwen", input, EvidenceResult.class);
            assertTrue(res.spans().isEmpty());
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t1ExtQwn04_liveGroundedSpansWithinBounds() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            String srcText = "Delivery was postponed to Tuesday. Invoice #99 is paid.";
            ObjectNode input = obj().put("criterion", "new delivery day").put("maxMatches", 2);
            input.set("sources", arr().add(textPart("s1", srcText)));
            EvidenceResult res = h.invokeResultAs("text.extract.qwen", input, EvidenceResult.class);
            assertTrue(res.spans().size() <= 2);
            for (TextSpan span : res.spans()) {
                assertEquals("s1", span.sourceId());
                assertTrue(span.start() >= 0 && span.start() < span.end() && span.end() <= srcText.length());
                assertEquals(srcText.substring(span.start(), span.end()), span.text());
            }
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t1ExtQwn05_liveExplicitFamilyOverride() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            String p1 = "Payment due on 2026-12-15.";
            String p2 = "Contact anna@example.com for details.";
            ObjectNode input = obj().put("criterion", "payment due date").put("maxMatches", 3);
            input.set("sources", arr().add(textPart("p1", p1)).add(textPart("p2", p2)));
            ObjectNode inspection = h.invokeFamilyAndExpectSuccess(FAMILY_EXTRACT_EVIDENCE, "text.extract.qwen", input);
            assertEquals("text.extract.qwen", rootCall(inspection).path("operationId").asText());
            EvidenceResult res = E2ESupport.fromJson(rootCall(inspection).get("result"), EvidenceResult.class);
            assertTrue(res.spans().size() <= 3);
        }
    }

    // --- 22. text.summarize.extractive ---

    @Test
    void t1SumExt01_registeredInSummarizeTextFamily() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("text.summarize.extractive");
            assertTrue(op.path("available").asBoolean());
            assertEquals(FAMILY_SUMMARIZE_TEXT, op.path("family").asText());
            assertTrue(h.availableFamilyIds(FAMILY_SUMMARIZE_TEXT).contains("text.summarize.extractive"));
        }
    }

    @Test
    void t1SumExt02_focusedExtractionMatchesExactExcerpt() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("focus", "Cost").put("languageTag", "en").put("maxChars", 80);
            input.set("sources", arr().add(textPart("note-1", "Due: 2026-12-01. Cost: EUR 50.")));
            SummaryResult res = h.invokeResultAs("text.summarize.extractive", input, SummaryResult.class);
            assertEquals("Cost: EUR 50.", res.text());
            assertEquals(List.of(new TextSpan("note-1", 17, 30, "Cost: EUR 50.")), res.excerpts());
        }
    }

    @Test
    void t1SumExt03_familyInvokeGeneralBlankFocus() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("focus", "").put("languageTag", "en").put("maxChars", 100);
            input.set("sources", arr().add(textPart("s1", "Alpha beta alpha. Gamma delta.")));
            ObjectNode inspection = h.invokeFamilyAndExpectSuccess(FAMILY_SUMMARIZE_TEXT, null, input);
            assertEquals("text.summarize.extractive", rootCall(inspection).path("operationId").asText());
            SummaryResult res = E2ESupport.fromJson(rootCall(inspection).get("result"), SummaryResult.class);
            assertFalse(res.text().isEmpty());
            assertTrue(res.text().length() <= 100);
            assertFalse(res.excerpts().isEmpty());
        }
    }

    @Test
    void t1SumExt04_directPreferredWithConfiguredCatalanStopwords() throws Exception {
        Path sw = tempDir.resolve("ca-stopwords.txt");
        Files.writeString(sw, "de\nla\ni\n");
        seedStopwords(tempDir, Map.of("ca", sw));
        try (var rt = newDirectRuntime(tempDir)) {
            var summarizer = rt.bindings().operations().preferred(SummarizeText.class);
            List<TextPart> parts = List.of(new TextPart("doc",
                    "La sessi\u00f3 de revisi\u00f3 comen\u00e7a dem\u00e0. La nota de servei est\u00e0 arxivada."));
            SummaryResult res = summarizer.call(new SummaryRequest(parts, "de la revisi\u00f3", "ca", 100));
            assertEquals("La sessi\u00f3 de revisi\u00f3 comen\u00e7a dem\u00e0.", res.text());
            assertEquals(1, res.excerpts().size());
            TextSpan span = res.excerpts().get(0);
            assertEquals(parts.get(0).text().substring(span.start(), span.end()), span.text());
        }
    }

    @Test
    void t1SumExt05_multiPartSpanishJoinedWithNewlineInOriginalOrder() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String p1 = "El informe llega ma\u00f1ana. Detalle menor.";
            String p2 = "El informe incluye cifras.";
            ObjectNode input = obj().put("focus", "informe").put("languageTag", "es").put("maxChars", 200);
            input.set("sources", arr().add(textPart("p1", p1)).add(textPart("p2", p2)));
            SummaryResult res = h.invokeResultAs("text.summarize.extractive", input, SummaryResult.class);
            assertEquals("El informe llega ma\u00f1ana.\nEl informe incluye cifras.", res.text());
            assertEquals(2, res.excerpts().size());
            assertEquals("p1", res.excerpts().get(0).sourceId());
            assertEquals("p2", res.excerpts().get(1).sourceId());
        }
    }

    // --- 23. text.summarize.qwen ---

    @Test
    void t1SumQwn01_unavailableWhenQwenDisabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("text.summarize.qwen");
            assertFalse(op.path("available").asBoolean());
            assertFalse(op.path("reason").asText().isBlank());
            assertFalse(h.availableFamilyIds(FAMILY_SUMMARIZE_TEXT).contains("text.summarize.qwen"));
        }
    }

    @Test
    void t1SumQwn02_refusedWhenQwenDisabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("focus", "").put("languageTag", "en").put("maxChars", 50);
            input.set("sources", arr().add(textPart("s1", "hello")));
            assertFalse(h.expectInvokeError("text.summarize.qwen", input).isBlank());
        }
        try (var rt = newDirectRuntime(tempDir)) {
            assertThrows(IllegalArgumentException.class,
                    () -> rt.bindings().operations().require("text.summarize.qwen", SummarizeText.class));
        }
    }

    @Test
    void t1SumQwn03_enabledEmptyAndBlankSourcesShortCircuitOffline() throws Exception {
        seedPlaceholderQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode empty = obj().put("focus", "cost").put("languageTag", "en").put("maxChars", 80);
            empty.set("sources", arr());
            SummaryResult r1 = h.invokeResultAs("text.summarize.qwen", empty, SummaryResult.class);
            assertEquals(new SummaryResult("", List.of()), r1);

            ObjectNode blank = obj().put("focus", "cost").put("languageTag", "en").put("maxChars", 80);
            blank.set("sources", arr().add(textPart("s1", "   \n  ")));
            SummaryResult r2 = h.invokeResultAs("text.summarize.qwen", blank, SummaryResult.class);
            assertEquals(new SummaryResult("", List.of()), r2);
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t1SumQwn04_liveBoundedAbstractiveSummary() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("focus", "meeting").put("languageTag", "en").put("maxChars", 120);
            input.set("sources", arr().add(textPart("s1",
                    "The meeting is on Monday at 10:00 in Room B. Bring the signed contract.")));
            SummaryResult res = h.invokeResultAs("text.summarize.qwen", input, SummaryResult.class);
            assertTrue(res.text().length() <= 120);
            assertTrue(res.text().isEmpty() || !res.text().isBlank());
            assertTrue(res.excerpts().isEmpty());
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t1SumQwn05_liveExplicitOverrideCatalan() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("focus", "reuni\u00f3").put("languageTag", "ca").put("maxChars", 120);
            input.set("sources", arr().add(textPart("s1",
                    "La reuni\u00f3 ser\u00e0 dilluns a les deu a la sala B.")));
            ObjectNode inspection = h.invokeFamilyAndExpectSuccess(FAMILY_SUMMARIZE_TEXT, "text.summarize.qwen", input);
            assertEquals("text.summarize.qwen", rootCall(inspection).path("operationId").asText());
            SummaryResult res = E2ESupport.fromJson(rootCall(inspection).get("result"), SummaryResult.class);
            assertTrue(res.text().length() <= 120);
            assertTrue(res.excerpts().isEmpty());
        }
    }

    // --- 24. text.reformulate.lines ---

    @Test
    void t1RefLin01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("text.reformulate.lines");
            assertTrue(op.path("available").asBoolean());
            assertEquals(LineFormatRequest.class.getName(), op.path("inputType").asText());
            assertEquals(ReformulationResult.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1RefLin02_bulletsForm() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ReformulationResult res = h.invokeResultAs("text.reformulate.lines",
                    obj().put("text", "Due: 2026-12-01\nCost: EUR 50").put("form", "BULLETS"),
                    ReformulationResult.class);
            assertEquals("- Due: 2026-12-01\n- Cost: EUR 50", res.text());
        }
    }

    @Test
    void t1RefLin03_numberedFormStripsCrlfAndBlankLines() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ReformulationResult res = h.invokeResultAs("text.reformulate.lines",
                    obj().put("text", "  First  \r\n\r\n  Second \n").put("form", "NUMBERED"),
                    ReformulationResult.class);
            assertEquals("1. First\n2. Second", res.text());
        }
    }

    @Test
    void t1RefLin04_directRequireParagraphForm() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require(
                    "text.reformulate.lines", LineFormatRequest.class, ReformulationResult.class);
            ReformulationResult res = op.call(new LineFormatRequest(" Alpha \n\n Beta \n Gamma ", LineForm.PARAGRAPH));
            assertEquals("Alpha Beta Gamma", res.text());
        }
    }

    @Test
    void t1RefLin05_preservesExistingPrefixesVerbatim() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ReformulationResult res = h.invokeResultAs("text.reformulate.lines",
                    obj().put("text", "- already bulleted\n1. already numbered").put("form", "BULLETS"),
                    ReformulationResult.class);
            assertEquals("- - already bulleted\n- 1. already numbered", res.text());
        }
    }

    // --- 25. text.reformulate.qwen ---

    @Test
    void t1RefQwn01_unavailableWhenQwenDisabledAndFamilyEmpty() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("text.reformulate.qwen");
            assertFalse(op.path("available").asBoolean());
            assertFalse(op.path("reason").asText().isBlank());
            assertTrue(h.availableFamilyIds(FAMILY_REFORMULATE_TEXT).isEmpty());
        }
    }

    @Test
    void t1RefQwn02_refusedByIdAndFamilyWhenQwenDisabled() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("text", "Send report").put("purpose", "polite")
                    .put("languageTag", "en").put("maxChars", 80);
            assertFalse(h.expectInvokeError("text.reformulate.qwen", input).isBlank());
            assertFalse(h.expectFamilyInvokeError(FAMILY_REFORMULATE_TEXT, null, input).isBlank());
        }
        try (var rt = newDirectRuntime(tempDir)) {
            assertThrows(IllegalArgumentException.class,
                    () -> rt.bindings().operations().preferred(ReformulateText.class));
            assertThrows(IllegalArgumentException.class,
                    () -> rt.bindings().operations().require("text.reformulate.qwen", ReformulateText.class));
        }
    }

    @Test
    void t1RefQwn03_enabledBlankTextShortCircuitsOffline() throws Exception {
        seedPlaceholderQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            ReformulationResult res = h.invokeResultAs("text.reformulate.qwen",
                    obj().put("text", "  \t\n ").put("purpose", "make polite")
                            .put("languageTag", "en").put("maxChars", 80),
                    ReformulationResult.class);
            assertEquals("", res.text());
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t1RefQwn04_liveBoundedRewrite() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            ReformulationResult res = h.invokeResultAs("text.reformulate.qwen",
                    obj().put("text", "Send the report by Tuesday.").put("purpose", "make polite")
                            .put("languageTag", "en").put("maxChars", 120),
                    ReformulationResult.class);
            assertTrue(res.text().length() <= 120);
            assertTrue(res.text().isEmpty() || !res.text().isBlank());
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t1RefQwn05_liveRoutinePreferredSoleMember() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine(
                    "UseReformulatePreferred", ReformulationRequest.class, ReformulationResult.class, """
                    return operations().preferred(ReformulateText.class).call(input);
                    """);
            h.restart();
            ObjectNode input = obj().put("text", "Send the file now.").put("purpose", "polite")
                    .put("languageTag", "en").put("maxChars", 120);
            ObjectNode inspection = h.invokeAndExpectSuccess(rid, input);
            assertEquals("text.reformulate.qwen",
                    childCalls(inspection, rootCall(inspection).path("callId").asText())
                            .get(0).path("operationId").asText());
        }
    }

    // =========================================================================
    // T1.C Learning & Structural (11 x 5 = 55)
    // =========================================================================

    // --- 26. classify.examples.nearest ---

    @Test
    void t1ClsNr01_registeredInClassifyExamplesFamily() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("classify.examples.nearest");
            assertTrue(op.path("available").asBoolean());
            assertEquals(FAMILY_CLASSIFY_EXAMPLES, op.path("family").asText());
            assertTrue(h.availableFamilyIds(FAMILY_CLASSIFY_EXAMPLES).contains("classify.examples.nearest"));
        }
    }

    @Test
    void t1ClsNr02_classifiesExactFixture() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("text", "invoice");
            input.set("examples", arr()
                    .add(labeledText("invoice", "invoice invoice"))
                    .add(labeledText("meeting", "meeting meeting")));
            Classification res = h.invokeResultAs("classify.examples.nearest", input, Classification.class);
            assertEquals(Optional.of("invoice"), res.label());
        }
    }

    @Test
    void t1ClsNr03_familyExplicitOverride() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("text", "invoice");
            input.set("examples", arr()
                    .add(labeledText("invoice", "invoice invoice"))
                    .add(labeledText("meeting", "meeting meeting")));
            ObjectNode inspection = h.invokeFamilyAndExpectSuccess(
                    FAMILY_CLASSIFY_EXAMPLES, "classify.examples.nearest", input);
            assertEquals("classify.examples.nearest", rootCall(inspection).path("operationId").asText());
            Classification res = E2ESupport.fromJson(rootCall(inspection).get("result"), Classification.class);
            assertEquals(Optional.of("invoice"), res.label());
        }
    }

    @Test
    void t1ClsNr04_routinePreferredWithFamilyPreferences() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveFamilyRoutine("UseClassifyPref", ClassifyExamples.class, """
                    return operations().preferred(ClassifyExamples.class).call(input);
                    """);
            h.restart();
            h.saveFamilyPreferences(Map.of(FAMILY_CLASSIFY_EXAMPLES, "classify.examples.nearest"));
            ObjectNode input = obj().put("text", "payment due");
            input.set("examples", arr()
                    .add(labeledText("invoice", "invoice payment due"))
                    .add(labeledText("meeting", "team due")));
            ObjectNode inspection = h.invokeAndExpectSuccess(rid, input);
            Classification res = E2ESupport.fromJson(rootCall(inspection).get("result"), Classification.class);
            assertEquals(Optional.of("invoice"), res.label());
            assertEquals("classify.examples.nearest",
                    childCalls(inspection, rootCall(inspection).path("callId").asText())
                            .get(0).path("operationId").asText());
        }
    }

    @Test
    void t1ClsNr05_respectsSavedSettingsAfterRestart() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            h.saveSettings("classify.examples.nearest", obj().put("minimum", 0.5).put("margin", 0.2));
            h.restart();
            ObjectNode input = obj().put("text", "invoice alpha");
            input.set("examples", arr()
                    .add(labeledText("invoice", "invoice"))
                    .add(labeledText("meeting", "meeting")));
            Classification res = h.invokeResultAs("classify.examples.nearest", input, Classification.class);
            assertEquals(Optional.of("invoice"), res.label());
        }
    }

    // --- 27. classify.examples.nb ---

    @Test
    void t1ClsNb01_registeredInClassifyExamplesFamily() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("classify.examples.nb");
            assertTrue(op.path("available").asBoolean());
            assertEquals(FAMILY_CLASSIFY_EXAMPLES, op.path("family").asText());
            assertTrue(h.availableFamilyIds(FAMILY_CLASSIFY_EXAMPLES).contains("classify.examples.nb"));
        }
    }

    @Test
    void t1ClsNb02_classifiesExactFixture() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("text", "invoice");
            input.set("examples", arr()
                    .add(labeledText("invoice", "invoice invoice"))
                    .add(labeledText("meeting", "meeting meeting")));
            Classification res = h.invokeResultAs("classify.examples.nb", input, Classification.class);
            assertEquals(Optional.of("invoice"), res.label());
        }
    }

    @Test
    void t1ClsNb03_familyExplicitOverride() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("text", "meeting");
            input.set("examples", arr()
                    .add(labeledText("invoice", "invoice invoice"))
                    .add(labeledText("meeting", "meeting meeting")));
            ObjectNode inspection = h.invokeFamilyAndExpectSuccess(
                    FAMILY_CLASSIFY_EXAMPLES, "classify.examples.nb", input);
            assertEquals("classify.examples.nb", rootCall(inspection).path("operationId").asText());
            Classification res = E2ESupport.fromJson(rootCall(inspection).get("result"), Classification.class);
            assertEquals(Optional.of("meeting"), res.label());
        }
    }

    @Test
    void t1ClsNb04_directPreferredSingleClassKnownTerm() throws Exception {
        seedFamilyPreferences(tempDir, Map.of(FAMILY_CLASSIFY_EXAMPLES, "classify.examples.nb"));
        try (var rt = newDirectRuntime(tempDir)) {
            var classifier = rt.bindings().operations().preferred(ClassifyExamples.class);
            Classification res = classifier.call(new ClassifyExamplesRequest(
                    "restart", List.of(new LabeledText("ops", "restart core"))));
            assertEquals(Optional.of("ops"), res.label());
        }
    }

    @Test
    void t1ClsNb05_repeatedTermFrequenciesMatter() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("text", "foo foo");
            input.set("examples", arr()
                    .add(labeledText("a", "foo foo bar"))
                    .add(labeledText("b", "bar baz")));
            Classification res = h.invokeResultAs("classify.examples.nb", input, Classification.class);
            assertEquals(Optional.of("a"), res.label());
        }
    }

    // --- 28. classify.nb.fit ---

    @Test
    void t1NbFit01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("classify.nb.fit");
            assertTrue(op.path("available").asBoolean());
            assertEquals(FitNbRequest.class.getName(), op.path("inputType").asText());
            assertEquals(NbModel.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1NbFit02_fitsExactCounts() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().set("examples", arr()
                    .add(labeledText("invoice", "invoice invoice"))
                    .add(labeledText("meeting", "meeting meeting")));
            NbModel model = h.invokeResultAs("classify.nb.fit", input, NbModel.class);
            assertEquals(List.of(
                    new NbLabel("invoice", 1L, Map.of("invoice", 2L)),
                    new NbLabel("meeting", 1L, Map.of("meeting", 2L))), model.labels());
        }
    }

    @Test
    void t1NbFit03_directRequireSortsLabelsAndTerms() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var fitter = rt.bindings().operations().require("classify.nb.fit", FitNbRequest.class, NbModel.class);
            NbModel model = fitter.call(new FitNbRequest(List.of(
                    new LabeledText("z", "zebra alpha"),
                    new LabeledText("a", "beta alpha"))));
            assertEquals(List.of("a", "z"), model.labels().stream().map(NbLabel::label).toList());
            assertEquals(1L, model.labels().get(0).documentCount());
            assertEquals(Map.of("alpha", 1L, "beta", 1L), model.labels().get(0).termCounts());
            assertEquals(1L, model.labels().get(1).documentCount());
            assertEquals(Map.of("alpha", 1L, "zebra", 1L), model.labels().get(1).termCounts());
        }
    }

    @Test
    void t1NbFit04_aggregatesMultipleExamplesPerLabel() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().set("examples", arr()
                    .add(labeledText("ops", "log error"))
                    .add(labeledText("ops", "error trace")));
            NbModel model = h.invokeResultAs("classify.nb.fit", input, NbModel.class);
            assertEquals(1, model.labels().size());
            NbLabel ops = model.labels().get(0);
            assertEquals(2L, ops.documentCount());
            assertEquals(Map.of("error", 2L, "log", 1L, "trace", 1L), ops.termCounts());
        }
    }

    @Test
    void t1NbFit05_normalizesNfcKeys() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().set("examples", arr()
                    .add(labeledText("ca", "CAF\u00c9 cafe\u0301")));
            NbModel model = h.invokeResultAs("classify.nb.fit", input, NbModel.class);
            assertEquals(Map.of("caf\u00e9", 2L), model.labels().get(0).termCounts());
        }
    }

    // --- 29. classify.nb.fitted ---

    @Test
    void t1NbFtd01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("classify.nb.fitted");
            assertTrue(op.path("available").asBoolean());
            assertEquals(ClassifyNbRequest.class.getName(), op.path("inputType").asText());
            assertEquals(Classification.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1NbFtd02_classifiesWithFittedModel() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            NbModel model = new NbModel(List.of(
                    new NbLabel("invoice", 1L, Map.of("invoice", 2L)),
                    new NbLabel("meeting", 1L, Map.of("meeting", 2L))));
            Classification res = h.invokeResultAs("classify.nb.fitted",
                    toJson(new ClassifyNbRequest("invoice", model)), Classification.class);
            assertEquals(Optional.of("invoice"), res.label());
        }
    }

    @Test
    void t1NbFtd03_directRequirePriorMatchesRawNb() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var fitter = rt.bindings().operations().require("classify.nb.fit", FitNbRequest.class, NbModel.class);
            var fitted = rt.bindings().operations().require(
                    "classify.nb.fitted", ClassifyNbRequest.class, Classification.class);
            var raw = rt.bindings().operations().require("classify.examples.nb", ClassifyExamples.class);

            List<LabeledText> examples = List.of(
                    new LabeledText("a", "shared"),
                    new LabeledText("a", "shared"),
                    new LabeledText("a", "shared"),
                    new LabeledText("b", "shared"));
            NbModel model = fitter.call(new FitNbRequest(examples));
            assertEquals(raw.call(new ClassifyExamplesRequest("shared", examples)),
                    fitted.call(new ClassifyNbRequest("shared", model)));
            assertEquals(Optional.of("a"), fitted.call(new ClassifyNbRequest("shared", model)).label());
        }
    }

    @Test
    void t1NbFtd04_ignoresOutOfVocabularyTerms() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            NbModel model = new NbModel(List.of(
                    new NbLabel("invoice", 1L, Map.of("invoice", 2L)),
                    new NbLabel("meeting", 1L, Map.of("meeting", 2L))));
            Classification res = h.invokeResultAs("classify.nb.fitted",
                    toJson(new ClassifyNbRequest("invoice xyzzy", model)), Classification.class);
            assertEquals(Optional.of("invoice"), res.label());
        }
    }

    @Test
    void t1NbFtd05_respectsMinimumLogLeadSettingAfterRestart() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            h.saveSettings("classify.nb", obj().put("minimumLogLead", 1.0));
            h.restart();
            NbModel model = new NbModel(List.of(
                    new NbLabel("invoice", 3L, Map.of("invoice", 3L)),
                    new NbLabel("meeting", 1L, Map.of("invoice", 1L))));
            Classification res = h.invokeResultAs("classify.nb.fitted",
                    toJson(new ClassifyNbRequest("invoice", model)), Classification.class);
            assertEquals(Optional.of("invoice"), res.label());
        }
    }

    // --- 30. estimate.mean ---

    @Test
    void t1EstMn01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("estimate.mean");
            assertTrue(op.path("available").asBoolean());
            assertEquals(Observations.class.getName(), op.path("inputType").asText());
            assertEquals(Estimate.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1EstMn02_exactIntegerMean() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Estimate res = h.invokeResultAs("estimate.mean",
                    obj().set("values", arr().add("10").add("12").add("8")), Estimate.class);
            assertEquals(3L, res.count());
            assertEquals(0, new BigDecimal("10").compareTo(res.value().orElseThrow()));
        }
    }

    @Test
    void t1EstMn03_exactDecimalSumWithoutFloatError() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Estimate res = h.invokeResultAs("estimate.mean",
                    obj().set("values", arr().add("0.1").add("0.2")), Estimate.class);
            assertEquals(2L, res.count());
            assertEquals(0, new BigDecimal("0.15").compareTo(res.value().orElseThrow()));
        }
    }

    @Test
    void t1EstMn04_directRequireDecimal128Precision() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require("estimate.mean", Observations.class, Estimate.class);
            Estimate res = op.call(new Observations(List.of(
                    BigDecimal.ONE, BigDecimal.valueOf(2), BigDecimal.valueOf(100))));
            assertEquals(3L, res.count());
            assertEquals(0, new BigDecimal("34.33333333333333333333333333333333")
                    .compareTo(res.value().orElseThrow()));
        }
    }

    @Test
    void t1EstMn05_negativeAndZeroCancelToZero() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Estimate res = h.invokeResultAs("estimate.mean",
                    obj().set("values", arr().add("-5.5").add("0").add("5.5")), Estimate.class);
            assertEquals(3L, res.count());
            assertEquals(0, BigDecimal.ZERO.compareTo(res.value().orElseThrow()));
        }
    }

    // --- 31. estimate.median ---

    @Test
    void t1EstMd01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("estimate.median");
            assertTrue(op.path("available").asBoolean());
            assertEquals(Observations.class.getName(), op.path("inputType").asText());
            assertEquals(Estimate.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1EstMd02_unsortedOddCount() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Estimate res = h.invokeResultAs("estimate.median",
                    obj().set("values", arr().add("100").add("1").add("2")), Estimate.class);
            assertEquals(3L, res.count());
            assertEquals(0, new BigDecimal("2").compareTo(res.value().orElseThrow()));
        }
    }

    @Test
    void t1EstMd03_evenCountMidpoint() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Estimate res = h.invokeResultAs("estimate.median",
                    obj().set("values", arr().add("2").add("1")), Estimate.class);
            assertEquals(2L, res.count());
            assertEquals(0, new BigDecimal("1.5").compareTo(res.value().orElseThrow()));
        }
    }

    @Test
    void t1EstMd04_directRequireFourValuesDecimalMidpoint() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require("estimate.median", Observations.class, Estimate.class);
            Estimate res = op.call(new Observations(List.of(
                    new BigDecimal("0.1"), new BigDecimal("0.2"),
                    new BigDecimal("0.9"), new BigDecimal("1.0"))));
            assertEquals(4L, res.count());
            assertEquals(0, new BigDecimal("0.55").compareTo(res.value().orElseThrow()));
        }
    }

    @Test
    void t1EstMd05_negativeDuplicates() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Estimate res = h.invokeResultAs("estimate.median",
                    obj().set("values", arr().add("-3.50").add("-3.5").add("-3.500")), Estimate.class);
            assertEquals(3L, res.count());
            assertEquals(0, new BigDecimal("-3.5").compareTo(res.value().orElseThrow()));
        }
    }

    // --- 32. estimate.mean.update ---

    @Test
    void t1EstUp01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("estimate.mean.update");
            assertTrue(op.path("available").asBoolean());
            assertEquals(UpdateMeanRequest.class.getName(), op.path("inputType").asText());
            assertEquals(MeanState.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1EstUp02_updatesExistingState() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj();
            input.set("previous", obj().put("count", 3).put("sum", "30"));
            input.set("added", arr().add("20"));
            MeanState res = h.invokeResultAs("estimate.mean.update", input, MeanState.class);
            assertEquals(4L, res.count());
            assertEquals(0, new BigDecimal("50").compareTo(res.sum()));
        }
    }

    @Test
    void t1EstUp03_freshAccumulationFromZero() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj();
            input.set("previous", obj().put("count", 0).put("sum", "0"));
            input.set("added", arr().add("10.25").add("4.75"));
            MeanState res = h.invokeResultAs("estimate.mean.update", input, MeanState.class);
            assertEquals(2L, res.count());
            assertEquals(0, new BigDecimal("15").compareTo(res.sum()));
        }
    }

    @Test
    void t1EstUp04_directRequireChainedExactSum() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require(
                    "estimate.mean.update", UpdateMeanRequest.class, MeanState.class);
            MeanState s1 = op.call(new UpdateMeanRequest(
                    new MeanState(0L, BigDecimal.ZERO),
                    List.of(BigDecimal.ONE, BigDecimal.valueOf(2))));
            MeanState s2 = op.call(new UpdateMeanRequest(s1, List.of(BigDecimal.valueOf(100))));
            assertEquals(3L, s2.count());
            assertEquals(0, BigDecimal.valueOf(103).compareTo(s2.sum()));
        }
    }

    @Test
    void t1EstUp05_emptyBatchLeavesStateEquivalent() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj();
            input.set("previous", obj().put("count", 2).put("sum", "7.5"));
            input.set("added", arr());
            MeanState res = h.invokeResultAs("estimate.mean.update", input, MeanState.class);
            assertEquals(2L, res.count());
            assertEquals(0, new BigDecimal("7.5").compareTo(res.sum()));
        }
    }

    // --- 33. estimate.mean.prepared ---

    @Test
    void t1EstPr01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("estimate.mean.prepared");
            assertTrue(op.path("available").asBoolean());
            assertEquals(MeanState.class.getName(), op.path("inputType").asText());
            assertEquals(Estimate.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1EstPr02_computesPreparedMean() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Estimate res = h.invokeResultAs("estimate.mean.prepared",
                    obj().put("count", 4).put("sum", "50"), Estimate.class);
            assertEquals(4L, res.count());
            assertEquals(0, new BigDecimal("12.5").compareTo(res.value().orElseThrow()));
        }
    }

    @Test
    void t1EstPr03_directRequireMatchesRawMeanDecimal128() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var prep = rt.bindings().operations().require("estimate.mean.prepared", MeanState.class, Estimate.class);
            var raw = rt.bindings().operations().require("estimate.mean", Observations.class, Estimate.class);
            Estimate ePrep = prep.call(new MeanState(3L, BigDecimal.valueOf(103)));
            Estimate eRaw = raw.call(new Observations(List.of(
                    BigDecimal.ONE, BigDecimal.valueOf(2), BigDecimal.valueOf(100))));
            assertEquals(eRaw.count(), ePrep.count());
            assertEquals(0, eRaw.value().orElseThrow().compareTo(ePrep.value().orElseThrow()));
        }
    }

    @Test
    void t1EstPr04_negativeSum() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Estimate res = h.invokeResultAs("estimate.mean.prepared",
                    obj().put("count", 2).put("sum", "-5.5"), Estimate.class);
            assertEquals(2L, res.count());
            assertEquals(0, new BigDecimal("-2.75").compareTo(res.value().orElseThrow()));
        }
    }

    @Test
    void t1EstPr05_zeroCountWithScaledZeroSum() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Estimate res = h.invokeResultAs("estimate.mean.prepared",
                    obj().put("count", 0).put("sum", "0.00"), Estimate.class);
            assertEquals(0L, res.count());
            assertEquals(Optional.empty(), res.value());
        }
    }

    // --- 34. match.keys ---

    @Test
    void t1MthKey01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("match.keys");
            assertTrue(op.path("available").asBoolean());
            assertEquals(MatchKeysRequest.class.getName(), op.path("inputType").asText());
            assertEquals(Correspondences.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1MthKey02_pairsInLeftInputOrder() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj();
            input.set("left", arr()
                    .add(obj().put("id", "a").put("key", "k1"))
                    .add(obj().put("id", "b").put("key", "k2")));
            input.set("right", arr()
                    .add(obj().put("id", "x").put("key", "k2"))
                    .add(obj().put("id", "y").put("key", "k1")));
            Correspondences res = h.invokeResultAs("match.keys", input, Correspondences.class);
            assertEquals(2, res.pairs().size());
            assertEquals("a", res.pairs().get(0).leftId());
            assertEquals("y", res.pairs().get(0).rightId());
            assertEquals("b", res.pairs().get(1).leftId());
            assertEquals("x", res.pairs().get(1).rightId());
            assertTrue(res.unmatchedLeft().isEmpty());
            assertTrue(res.unmatchedRight().isEmpty());
        }
    }

    @Test
    void t1MthKey03_directRequirePreservesUnmatchedOrders() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require("match.keys", MatchKeysRequest.class, Correspondences.class);
            Correspondences res = op.call(new MatchKeysRequest(
                    List.of(new KeyedItem("l1", "u1"), new KeyedItem("l2", "k"), new KeyedItem("l3", "u2")),
                    List.of(new KeyedItem("r1", "v1"), new KeyedItem("r2", "k"), new KeyedItem("r3", "v2"))));
            assertEquals(1, res.pairs().size());
            assertEquals("l2", res.pairs().get(0).leftId());
            assertEquals("r2", res.pairs().get(0).rightId());
            assertEquals(List.of("l1", "l3"), res.unmatchedLeft());
            assertEquals(List.of("r1", "r3"), res.unmatchedRight());
        }
    }

    @Test
    void t1MthKey04_identicalIdsAcrossOppositeSidesAllowed() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj();
            input.set("left", arr().add(obj().put("id", "1").put("key", "alpha")));
            input.set("right", arr().add(obj().put("id", "1").put("key", "alpha")));
            Correspondences res = h.invokeResultAs("match.keys", input, Correspondences.class);
            assertEquals(1, res.pairs().size());
            assertEquals("1", res.pairs().get(0).leftId());
            assertEquals("1", res.pairs().get(0).rightId());
        }
    }

    @Test
    void t1MthKey05_unicodeExactKeys() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj();
            input.set("left", arr().add(obj().put("id", "l1").put("key", "caf\u00e8")));
            input.set("right", arr().add(obj().put("id", "r1").put("key", "caf\u00e8")));
            Correspondences res = h.invokeResultAs("match.keys", input, Correspondences.class);
            assertEquals(1, res.pairs().size());
        }
    }

    // --- 35. match.weighted ---

    @Test
    void t1MthWgt01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("match.weighted");
            assertTrue(op.path("available").asBoolean());
            assertEquals(WeightedMatchRequest.class.getName(), op.path("inputType").asText());
            assertEquals(WeightedMatch.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1MthWgt02_jointMaximumOverGreedyCounterexample() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj();
            input.set("leftIds", arr().add("A").add("B"));
            input.set("rightIds", arr().add("X").add("Y"));
            input.set("evidence", arr()
                    .add(obj().put("leftId", "A").put("rightId", "X").put("weight", 9))
                    .add(obj().put("leftId", "A").put("rightId", "Y").put("weight", 8))
                    .add(obj().put("leftId", "B").put("rightId", "X").put("weight", 8)));
            WeightedMatch res = h.invokeResultAs("match.weighted", input, WeightedMatch.class);
            assertEquals(16L, res.totalWeight());
            assertEquals(2, res.matches().pairs().size());
            assertEquals("A", res.matches().pairs().get(0).leftId());
            assertEquals("Y", res.matches().pairs().get(0).rightId());
            assertEquals("B", res.matches().pairs().get(1).leftId());
            assertEquals("X", res.matches().pairs().get(1).rightId());
            assertTrue(res.matches().unmatchedLeft().isEmpty());
            assertTrue(res.matches().unmatchedRight().isEmpty());
        }
    }

    @Test
    void t1MthWgt03_maxWeightBeatsMaxCardinality() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj();
            input.set("leftIds", arr().add("A").add("B"));
            input.set("rightIds", arr().add("X").add("Y"));
            input.set("evidence", arr()
                    .add(obj().put("leftId", "A").put("rightId", "X").put("weight", 100))
                    .add(obj().put("leftId", "A").put("rightId", "Y").put("weight", 1))
                    .add(obj().put("leftId", "B").put("rightId", "X").put("weight", 1)));
            WeightedMatch res = h.invokeResultAs("match.weighted", input, WeightedMatch.class);
            assertEquals(100L, res.totalWeight());
            assertEquals(1, res.matches().pairs().size());
            assertEquals("A", res.matches().pairs().get(0).leftId());
            assertEquals("X", res.matches().pairs().get(0).rightId());
            assertEquals(List.of("B"), res.matches().unmatchedLeft());
            assertEquals(List.of("Y"), res.matches().unmatchedRight());
        }
    }

    @Test
    void t1MthWgt04_directRequireRectangularWithIsolatedVertex() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require(
                    "match.weighted", WeightedMatchRequest.class, WeightedMatch.class);
            WeightedMatch res = op.call(new WeightedMatchRequest(
                    List.of("L1", "L2", "L3"),
                    List.of("R1", "R2"),
                    List.of(
                            new PairEvidence("L1", "R1", 5),
                            new PairEvidence("L3", "R2", 7))));
            assertEquals(12L, res.totalWeight());
            assertEquals(List.of("L2"), res.matches().unmatchedLeft());
            assertTrue(res.matches().unmatchedRight().isEmpty());
            assertEquals(List.of("L1", "L3"),
                    res.matches().pairs().stream().map(p -> p.leftId()).toList());
        }
    }

    @Test
    void t1MthWgt05_identicalIdsOnLeftAndRightDisjointVertices() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj();
            input.set("leftIds", arr().add("n1").add("n2"));
            input.set("rightIds", arr().add("n1").add("n2"));
            input.set("evidence", arr()
                    .add(obj().put("leftId", "n1").put("rightId", "n2").put("weight", 5))
                    .add(obj().put("leftId", "n2").put("rightId", "n1").put("weight", 5)));
            WeightedMatch res = h.invokeResultAs("match.weighted", input, WeightedMatch.class);
            assertEquals(10L, res.totalWeight());
            assertEquals(2, res.matches().pairs().size());
        }
    }

    // --- 36. allocate.feasible.search ---

    @Test
    void t1AllFsc01_registeredAndAvailable() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode op = h.findOperation("allocate.feasible.search");
            assertTrue(op.path("available").asBoolean());
            assertEquals(AllocationRequest.class.getName(), op.path("inputType").asText());
            assertEquals(AllocationResult.class.getName(), op.path("outputType").asText());
        }
    }

    @Test
    void t1AllFsc02_singleItemFeasible() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            AllocationRequest req = new AllocationRequest(
                    List.of(new AllocationItem("a", 2L, List.of("x"))),
                    List.of(new AllocationDestination("x", 2L)),
                    10L, 1000L);
            AllocationResult res = h.invokeResultAs("allocate.feasible.search", toJson(req), AllocationResult.class);
            assertFeasibleAllocationWitness(req, res);
            assertTrue(res.visitedNodes() >= 1L);
        }
    }

    @Test
    void t1AllFsc03_backtrackingCounterexampleFindsExactPacking() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            AllocationRequest req = new AllocationRequest(
                    List.of(
                            new AllocationItem("a", 4L, List.of("X", "Y")),
                            new AllocationItem("b", 3L, List.of("X", "Y")),
                            new AllocationItem("c", 2L, List.of("X", "Y"))),
                    List.of(
                            new AllocationDestination("X", 5L),
                            new AllocationDestination("Y", 4L)),
                    100L, 5000L);
            AllocationResult res = h.invokeResultAs("allocate.feasible.search", toJson(req), AllocationResult.class);
            assertFeasibleAllocationWitness(req, res);
        }
    }

    @Test
    void t1AllFsc04_directRequireWithZeroCapacityBinAndSlack() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var op = rt.bindings().operations().require(
                    "allocate.feasible.search", AllocationRequest.class, AllocationResult.class);
            AllocationRequest req = new AllocationRequest(
                    List.of(
                            new AllocationItem("i1", 3L, List.of("Z", "W")),
                            new AllocationItem("i2", 2L, List.of("Z", "W")),
                            new AllocationItem("i3", 4L, List.of("W")),
                            new AllocationItem("i4", 1L, List.of("Z", "W"))),
                    List.of(
                            new AllocationDestination("Z", 0L),
                            new AllocationDestination("W", 10L)),
                    500L, 5000L);
            AllocationResult res = op.call(req);
            assertFeasibleAllocationWitness(req, res);
            assertTrue(res.placements().stream().allMatch(p -> "W".equals(p.destinationId())));
        }
    }

    @Test
    void t1AllFsc05_emptyItemsFeasibleWithOneVisitedNode() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            AllocationRequest req1 = new AllocationRequest(List.of(), List.of(), 10L, 1000L);
            AllocationResult res1 = h.invokeResultAs("allocate.feasible.search", toJson(req1), AllocationResult.class);
            assertEquals(AllocationStatus.FEASIBLE, res1.status());
            assertTrue(res1.placements().isEmpty());
            assertEquals(1L, res1.visitedNodes());

            AllocationRequest req2 = new AllocationRequest(
                    List.of(), List.of(new AllocationDestination("x", 0L)), 10L, 1000L);
            AllocationResult res2 = h.invokeResultAs("allocate.feasible.search", toJson(req2), AllocationResult.class);
            assertEquals(AllocationStatus.FEASIBLE, res2.status());
            assertTrue(res2.placements().isEmpty());
            assertEquals(1L, res2.visitedNodes());
        }
    }
}
