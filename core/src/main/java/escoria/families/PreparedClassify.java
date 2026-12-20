package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.classification.FittedNaiveBayesClassify;
import escoria.operations.classification.NaiveBayesFit;
import escoria.operations.classification.VectorCentroidFit;
import escoria.operations.support.OnnxTextEncoder;
import escoria.routines.CentroidClassifyRoutine;
import escoria.toolkit.ComputationalStateStore;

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

    record Input(String text, String modelName) {}

    record Result(String label, double score, boolean abstained) {}

    /** Fastest fitted classifier: reads retained Multinomial Naive Bayes token statistics. */
    static Class<? extends Operation<Input, Result>> fastest() {
        return FittedNaiveBayesClassify.class;
    }

    /** Prefers fitted vector centroids when an ONNX encoder is configured; otherwise falls back to Naive Bayes. */
    static Class<? extends Operation<Input, Result>> best() {
        return OnnxTextEncoder.isConfigured() ? CentroidClassifyRoutine.class : FittedNaiveBayesClassify.class;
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
        var store = new ComputationalStateStore();
        if (OnnxTextEncoder.isConfigured() && store.exists(VectorCentroidFit.KIND, modelName)) {
            return CentroidClassifyRoutine.class;
        }
        if (store.exists(NaiveBayesFit.KIND, modelName)) {
            return FittedNaiveBayesClassify.class;
        }
        if (store.exists(VectorCentroidFit.KIND, modelName)) {
            return CentroidClassifyRoutine.class;
        }
        throw new IllegalArgumentException(
                "No prepared classifier artifact found for model '" + modelName + "'.");
    }
}
