package escoria.families;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.protocol.InputHint;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.classification.FittedNaiveBayesClassify;
import escoria.operations.classification.NaiveBayesFit;
import escoria.operations.classification.VectorCentroidFit;
import escoria.operations.support.OnnxTextEncoder;
import escoria.routines.classification.CentroidClassifyRoutine;
import escoria.toolkit.ComputationalStateStore;
import java.util.Objects;

/**
 * Classifies text against a named prepared model trained from labeled examples, without refitting.
 *
 * <p>Implementations share the logical {@code modelName} contract: prepare a model once via
 * {@link NaiveBayesFit} (lexical statistics) and/or {@link VectorCentroidFit} (embedding centroids),
 * then invoke this family repeatedly. Scores are in {@code [0.0, 1.0]}; when {@code abstained} is
 * {@code true}, {@code label} is {@code ""} and {@code score} is {@code 0.0}.
 *
 * <p>Note: Human-authored keyword/regex rules have a distinct lifecycle (no labeled-example fitting)
 * and therefore live in standalone {@code RuleClassify} rather than this family.
 */
public interface PreparedClassify extends Family<PreparedClassify.Input, PreparedClassify.Result> {

    @Describe("Text to classify against a previously fitted named model.")
    record Input(
        @Describe("Input text to classify.") String text,
        @Describe(value = "Name of the fitted classifier artifact.", inputHint = InputHint.SHORT_TEXT) String modelName
    ) {}

    @Describe("Predicted class label, confidence score in [0, 1], and abstention flag.")
    record Result(
        @Describe("Selected class label, or empty string when abstained.") String label,
        @Describe("Score in [0.0, 1.0] (0.0 when abstained).") double score,
        @Describe("True when no class could be chosen unambiguously.") boolean abstained
    ) {}

    /** Fastest fitted classifier: reads retained Multinomial Naive Bayes token statistics. */
    static Class<? extends Operation<Input, Result>> fastest() {
        return FittedNaiveBayesClassify.class;
    }

    /** Prefers fitted vector centroids when an ONNX encoder is configured; otherwise falls back to Naive Bayes. */
    static Class<? extends Operation<Input, Result>> best() {
        return OnnxTextEncoder.isConfigured() ? CentroidClassifyRoutine.class : FittedNaiveBayesClassify.class;
    }

    /** Selects the best configured implementation for this Core's application root. */
    static Class<? extends Operation<Input, Result>> best(Core core) {
        Objects.requireNonNull(core, "core");
        return OnnxTextEncoder.isConfigured(core.getRoot()) ? CentroidClassifyRoutine.class : FittedNaiveBayesClassify.class;
    }

    /** Balanced default that requires no external ONNX encoder. */
    static Class<? extends Operation<Input, Result>> adaptive() {
        return FittedNaiveBayesClassify.class;
    }

    /**
     * Selects an implementation whose retained artifact actually exists for {@code modelName},
     * preferring {@link CentroidClassifyRoutine} when an encoder is configured and centroids are prepared,
     * otherwise {@link FittedNaiveBayesClassify} when Naive Bayes statistics are prepared.
     */
    static Class<? extends Operation<Input, Result>> forModel(String modelName) {
        return forModel(new ComputationalStateStore(), OnnxTextEncoder.isConfigured(), modelName);
    }

    /** Selects a prepared classifier using the running Core's retained artifacts and settings. */
    static Class<? extends Operation<Input, Result>> forModel(Core core, String modelName) {
        var root = Objects.requireNonNull(core, "core").getRoot();
        return forModel(ComputationalStateStore.forApplicationRoot(root), OnnxTextEncoder.isConfigured(root), modelName);
    }

    private static Class<? extends Operation<Input, Result>> forModel(
            ComputationalStateStore store, boolean encoderConfigured, String modelName) {
        if (encoderConfigured && store.exists(VectorCentroidFit.KIND, modelName)) {
            return CentroidClassifyRoutine.class;
        }
        if (store.exists(NaiveBayesFit.KIND, modelName)) {
            return FittedNaiveBayesClassify.class;
        }
        if (store.exists(VectorCentroidFit.KIND, modelName)) {
            throw new IllegalStateException("Prepared classifier '" + modelName
                + "' requires a configured text encoder.");
        }
        throw new IllegalArgumentException(
                "No prepared classifier artifact found for model '" + modelName + "'.");
    }
}
