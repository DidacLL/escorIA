package escoria.core.learning;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.learning.Classification;
import escoria.callable.learning.ClassifyExamplesRequest;
import escoria.callable.learning.ClassifyNbRequest;
import escoria.callable.learning.FitNbRequest;
import escoria.callable.learning.LabeledText;
import escoria.callable.learning.NbLabel;
import escoria.callable.learning.NbModel;
import escoria.core.FoundationAccess;
import escoria.core.Operations;
import escoria.core.PlanDSettings;
import escoria.core.Settings;
import escoria.core.semantic.E5Encoder;
import escoria.core.text.QwenLocalGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClassificationOperationsTest {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @TempDir
    Path tempDir;

    @Test
    void nearestMatchesSpecFixtureAndEmptyCases() throws Exception {
        var classifier = new NearestExamplesClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.0, 0.0);
        List<LabeledText> examples = List.of(
                new LabeledText("invoice", "invoice amount due"),
                new LabeledText("meeting", "meeting agenda notes"));

        assertEquals(Optional.of("invoice"),
                classifier.call(new ClassifyExamplesRequest("invoice", examples)).label());
        assertEquals(Optional.empty(),
                classifier.call(new ClassifyExamplesRequest("unseen", examples)).label());
        assertEquals(Optional.empty(),
                classifier.call(new ClassifyExamplesRequest("", examples)).label());
        assertEquals(Optional.empty(),
                classifier.call(new ClassifyExamplesRequest("   --- !!!   ", examples)).label());
        assertEquals(Optional.empty(),
                classifier.call(new ClassifyExamplesRequest("invoice", List.of())).label());
        assertEquals(Optional.empty(),
                classifier.call(new ClassifyExamplesRequest("invoice",
                        List.of(new LabeledText("a", "---"), new LabeledText("b", "...")))).label());
    }

    @Test
    void nearestAppliesMaxPerLabelUnicodePolicyAndTieTolerance() throws Exception {
        var classifier = new NearestExamplesClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.0, 0.0);

        // Duplicate identical examples within one label take MAX and do NOT create a tie
        List<LabeledText> dupSameLabel = List.of(
                new LabeledText("  Finance / Invoice  ", "Caf\u00e9 \u0130stanbul"),
                new LabeledText("  Finance / Invoice  ", "cafe\u0301 istanbul"));
        assertEquals(Optional.of("  Finance / Invoice  "),
                classifier.call(new ClassifyExamplesRequest("CAFE\u0301", dupSameLabel)).label());

        // Exact ties and differences <= 1e-12 remain unresolved
        List<LabeledText> tied = List.of(
                new LabeledText("invoice", "alpha beta"),
                new LabeledText("meeting", "alpha gamma"));
        assertEquals(Optional.empty(),
                classifier.call(new ClassifyExamplesRequest("alpha", tied)).label());

        // Single label resolves if score > 0 and >= minimum regardless of margin
        var strictMargin = new NearestExamplesClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.5, 0.9);
        assertEquals(Optional.of("invoice"),
                strictMargin.call(new ClassifyExamplesRequest(
                        "invoice",
                        List.of(new LabeledText("invoice", "invoice due")))).label());
        assertEquals(Optional.empty(),
                strictMargin.call(new ClassifyExamplesRequest(
                        "invoice",
                        List.of(new LabeledText("invoice", "invoice amount due")))).label());
    }

    @Test
    void nearestRespectsTieToleranceBoundaryAndLabelCollisions() throws Exception {
        var classifier = new NearestExamplesClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.0, 0.0);

        // Two distinct labels with identical text stay ambiguous
        assertEquals(Optional.empty(), classifier.call(new ClassifyExamplesRequest(
                "invoice",
                List.of(
                        new LabeledText("labelA", "invoice"),
                        new LabeledText("labelB", "invoice")))).label());

        // Near-tie: query has 2 tokens ("t0 t1"), A has 1_000_000_000? Too large; use 1/(N+1) vs 1/(N+2)
        // Wait: 1/3 vs 1/4 has diff 1/12 > 1e-12; we can still verify a small positive lead (e.g. 1/1000 vs 1/1001 ~ 1e-6 > 1e-12) resolves!
        StringBuilder sbA = new StringBuilder("hit");
        StringBuilder sbB = new StringBuilder("hit");
        for (int i = 0; i < 1000; i++) {
            sbA.append(" a").append(i);
            sbB.append(" b").append(i);
        }
        sbB.append(" b1000");
        assertEquals(Optional.of("A"), classifier.call(new ClassifyExamplesRequest(
                "hit",
                List.of(new LabeledText("A", sbA.toString()), new LabeledText("B", sbB.toString())))).label());
    }

    @Test
    void nearestEnforcesMinimumAndMarginBoundaries() throws Exception {
        // Query "a b", A="a b c" (2/3), B="a d e" (1/4): lead = 2/3 - 1/4 = 5/12 (~0.4166)
        List<LabeledText> examples = List.of(
                new LabeledText("A", "a b c"),
                new LabeledText("B", "a d e"));
        var pass = new NearestExamplesClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.66, 0.41);
        assertEquals(Optional.of("A"),
                pass.call(new ClassifyExamplesRequest("a b", examples)).label());

        var failMinimum = new NearestExamplesClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.67, 0.0);
        assertEquals(Optional.empty(),
                failMinimum.call(new ClassifyExamplesRequest("a b", examples)).label());

        var failMargin = new NearestExamplesClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.0, 0.42);
        assertEquals(Optional.empty(),
                failMargin.call(new ClassifyExamplesRequest("a b", examples)).label());
    }

    @Test
    void nearestValidatesExamplesBeforeEmptyQueryShortCircuit() {
        var classifier = new NearestExamplesClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.0, 0.0);
        assertThrows(IllegalArgumentException.class, () -> classifier.call(null));
        assertThrows(IllegalArgumentException.class, () -> classifier.call(
                new ClassifyExamplesRequest("", List.of(new LabeledText("   ", "valid")))));
        assertThrows(IllegalArgumentException.class, () -> classifier.call(
                new ClassifyExamplesRequest("", List.of(new LabeledText("label", "   ")))));
    }

    @Test
    void nbFitAndFittedMatchSpecFixtureAndRawParity() throws Exception {
        var fitOp = new NaiveBayesFitOperation(LearningTestSupport.DIRECT_BINDINGS);
        var fittedOp = new NaiveBayesFittedClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.0);
        var rawOp = new NaiveBayesExamplesClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.0);

        List<LabeledText> examples = List.of(
                new LabeledText("meeting", "meeting meeting"),
                new LabeledText("invoice", "invoice invoice"));

        NbModel model = fitOp.call(new FitNbRequest(examples));
        assertEquals(List.of("invoice", "meeting"), model.labels().stream().map(NbLabel::label).toList());
        assertEquals(new NbLabel("invoice", 1L, Map.of("invoice", 2L)), model.labels().get(0));
        assertEquals(new NbLabel("meeting", 1L, Map.of("meeting", 2L)), model.labels().get(1));

        for (String query : List.of("invoice", "meeting", "unseen", "invoice meeting", "", "!!!")) {
            Classification fitted = fittedOp.call(new ClassifyNbRequest(query, model));
            Classification raw = rawOp.call(new ClassifyExamplesRequest(query, examples));
            assertEquals(raw, fitted, "Parity mismatch for query: " + query);
        }
        assertEquals(Optional.of("invoice"), fittedOp.call(new ClassifyNbRequest("invoice", model)).label());
        assertEquals(Optional.empty(), fittedOp.call(new ClassifyNbRequest("unseen", model)).label());
        assertEquals(Optional.empty(), fittedOp.call(new ClassifyNbRequest("invoice meeting", model)).label());
    }

    @Test
    void nbHandlesMultiplicityPriorsSingleClassAndMinimumLogLead() throws Exception {
        var fitOp = new NaiveBayesFitOperation(LearningTestSupport.DIRECT_BINDINGS);
        var rawZero = new NaiveBayesExamplesClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.0);
        var fittedZero = new NaiveBayesFittedClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.0);
        var fittedStrict = new NaiveBayesFittedClassifier(LearningTestSupport.DIRECT_BINDINGS, 1.5);

        // Tokenless nonempty example increments documentCount only
        NbModel tokenlessIncluded = fitOp.call(new FitNbRequest(List.of(
                new LabeledText("A", "---"),
                new LabeledText("A", "alpha alpha"),
                new LabeledText("B", "alpha"))));
        assertEquals(2L, tokenlessIncluded.labels().get(0).documentCount());
        assertEquals(Map.of("alpha", 2L), tokenlessIncluded.labels().get(0).termCounts());

        // Single-class model: known term resolves, unknown term returns empty (priors skipped!)
        NbModel single = fitOp.call(new FitNbRequest(List.of(new LabeledText("only", "invoice"))));
        assertEquals(Optional.of("only"), fittedStrict.call(new ClassifyNbRequest("invoice", single)).label());
        assertEquals(Optional.empty(), fittedZero.call(new ClassifyNbRequest("unknown", single)).label());

        // Empty model -> empty classification
        NbModel emptyModel = fitOp.call(new FitNbRequest(List.of()));
        assertTrue(emptyModel.labels().isEmpty());
        assertEquals(Optional.empty(), fittedZero.call(new ClassifyNbRequest("invoice", emptyModel)).label());

        // Spec fixture lead is ln(3) ~ 1.0986 < 1.5
        List<LabeledText> balanced = List.of(
                new LabeledText("invoice", "invoice invoice"),
                new LabeledText("meeting", "meeting meeting"));
        NbModel balancedModel = fitOp.call(new FitNbRequest(balanced));
        assertEquals(Optional.of("invoice"), rawZero.call(new ClassifyExamplesRequest("invoice", balanced)).label());
        assertEquals(Optional.empty(), fittedStrict.call(new ClassifyNbRequest("invoice", balancedModel)).label());

        // Repeated query terms amplify log-likelihood lead (> 1.5 for "invoice invoice")
        assertEquals(Optional.of("invoice"),
                fittedStrict.call(new ClassifyNbRequest("invoice invoice", balancedModel)).label());

        // Class imbalance priors: 3 docs for "common" vs 1 doc for "rare", identical per-doc tokens
        NbModel imbalanced = fitOp.call(new FitNbRequest(List.of(
                new LabeledText("common", "shared"),
                new LabeledText("common", "shared"),
                new LabeledText("common", "shared"),
                new LabeledText("rare", "shared"))));
        assertEquals(Optional.of("common"),
                fittedZero.call(new ClassifyNbRequest("shared", imbalanced)).label());

        // 1e-9 tie tolerance boundary via prior ratio:
        // ln(2_000_000_001 / 2_000_000_000) ~ 5e-10 <= 1e-9 -> unresolved
        NbModel withinTieTolerance = new NbModel(List.of(
                new NbLabel("A", 2_000_000_000L, Map.of("shared", 1L)),
                new NbLabel("B", 2_000_000_001L, Map.of("shared", 1L))));
        assertEquals(Optional.empty(),
                fittedZero.call(new ClassifyNbRequest("shared", withinTieTolerance)).label());

        // ln(1_000_000_002 / 1_000_000_000) ~ 2e-9 > 1e-9 -> resolves to B
        NbModel outsideTieTolerance = new NbModel(List.of(
                new NbLabel("A", 1_000_000_000L, Map.of("shared", 1L)),
                new NbLabel("B", 1_000_000_002L, Map.of("shared", 1L))));
        assertEquals(Optional.of("B"),
                fittedZero.call(new ClassifyNbRequest("shared", outsideTieTolerance)).label());
    }

    @Test
    void nbValidatesModelStrictly() {
        var fitted = new NaiveBayesFittedClassifier(LearningTestSupport.DIRECT_BINDINGS, 0.0);

        assertThrows(IllegalArgumentException.class, () -> fitted.call(null));
        assertThrows(IllegalArgumentException.class, () -> fitted.call(
                new ClassifyNbRequest("x", new NbModel(List.of(
                        new NbLabel(" ", 1L, Map.of("x", 1L)))))));
        assertThrows(IllegalArgumentException.class, () -> fitted.call(
                new ClassifyNbRequest("x", new NbModel(List.of(
                        new NbLabel("a", 1L, Map.of("x", 1L)),
                        new NbLabel("a", 1L, Map.of("y", 1L)))))));
        assertThrows(IllegalArgumentException.class, () -> fitted.call(
                new ClassifyNbRequest("x", new NbModel(List.of(
                        new NbLabel("a", 0L, Map.of("x", 1L)))))));
        assertThrows(IllegalArgumentException.class, () -> fitted.call(
                new ClassifyNbRequest("x", new NbModel(List.of(
                        new NbLabel("a", 1L, Map.of("x", 0L)))))));
        assertThrows(IllegalArgumentException.class, () -> fitted.call(
                new ClassifyNbRequest("x", new NbModel(List.of(
                        new NbLabel("a", 1L, Map.of("Upper", 1L)))))));
        assertThrows(IllegalArgumentException.class, () -> fitted.call(
                new ClassifyNbRequest("x", new NbModel(List.of(
                        new NbLabel("a", 1L, Map.of("cafe\u0301", 1L)))))));
        assertThrows(IllegalArgumentException.class, () -> fitted.call(
                new ClassifyNbRequest("x", new NbModel(List.of(
                        new NbLabel("a", 1L, Map.of("two words", 1L)))))));
        assertThrows(ArithmeticException.class, () -> fitted.call(
                new ClassifyNbRequest("x", new NbModel(List.of(
                        new NbLabel("a", Long.MAX_VALUE, Map.of("x", 1L)),
                        new NbLabel("b", 1L, Map.of("y", 1L)))))));
    }

    @Test
    void invalidClassifierSettingsMarkAffectedOperationsUnavailableWithoutBreakingFit() throws Exception {
        Files.writeString(tempDir.resolve("classify-examples-nearest.json"),
                JSON.objectNode().put("minimum", 1.5).put("margin", 0.0).toString());
        Files.writeString(tempDir.resolve("classify-nb.json"),
                JSON.objectNode().put("minimumLogLead", -0.1).toString());

        Settings settings = FoundationAccess.newSettings(tempDir);
        PlanDSettings.register(settings);
        assertTrue(settings.effective(PlanDSettings.CLASSIFY_EXAMPLES_NEAREST).isNull());
        assertTrue(settings.effective(PlanDSettings.CLASSIFY_NB).isNull());

        try (E5Encoder e5 = new E5Encoder(settings, tempDir.resolve("native"));
             QwenLocalGenerator qwen = new QwenLocalGenerator(settings)) {
            Operations operations = FoundationAccess.newOperations(
                    LearningTestSupport.DIRECT_BINDINGS, settings, e5, qwen);
            var entriesById = FoundationAccess.entries(operations).stream()
                    .collect(java.util.stream.Collectors.toMap(Operations.Entry::id, e -> e));

            assertFalse(entriesById.get("classify.examples.nearest").unavailableReason() == null);
            assertFalse(entriesById.get("classify.examples.nb").unavailableReason() == null);
            assertFalse(entriesById.get("classify.nb.fitted").unavailableReason() == null);
            assertTrue(entriesById.get("classify.nb.fit").unavailableReason() == null);

            // Direct invocation of unavailable instances must throw IllegalStateException (no silent fallback)
            assertThrows(IllegalStateException.class, () -> entriesById.get("classify.examples.nearest")
                    .operation().call(null));
            assertThrows(IllegalStateException.class, () -> entriesById.get("classify.examples.nb")
                    .operation().call(null));
            assertThrows(IllegalStateException.class, () -> entriesById.get("classify.nb.fitted")
                    .operation().call(null));

            // classify.nb.fit still works normally
            var fitted = operations.require("classify.nb.fit", FitNbRequest.class, NbModel.class)
                    .call(new FitNbRequest(List.of(new LabeledText("a", "hello"))));
            assertEquals(1, fitted.labels().size());

            // Operations.resolve rejects unavailable operations
            assertThrows(IllegalArgumentException.class, () -> operations.require(
                    "classify.examples.nearest",
                    escoria.callable.learning.ClassifyExamples.class));
        }
    }
}
