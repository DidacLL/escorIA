package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.classification.CentroidClassify;
import escoria.operations.classification.FittedNaiveBayesClassify;
import escoria.operations.classification.RuleClassify;
import escoria.operations.support.OnnxTextEncoder;

/**
 * Classifies text against a named prepared model or ruleset without refitting.
 * Scores are in [0.0, 1.0]; when abstained is true, label is "" and score is 0.0.
 */
public interface PreparedClassify extends Family<PreparedClassify.Input, PreparedClassify.Result> {

    record Input(String text, String modelName) {}

    record Result(String label, double score, boolean abstained) {}

    static Class<? extends Operation<Input, Result>> fastest() {
        return RuleClassify.class;
    }

    static Class<? extends Operation<Input, Result>> best() {
        return OnnxTextEncoder.isConfigured() ? CentroidClassify.class : FittedNaiveBayesClassify.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return FittedNaiveBayesClassify.class;
    }
}
