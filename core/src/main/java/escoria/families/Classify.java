package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.classification.InlineNaiveBayesClassify;
import escoria.operations.classification.NaiveBayesFit;
import escoria.operations.classification.NearestExampleClassify;

import java.util.List;

/**
 * Classifies text against inline labeled examples.
 * Scores are in [0.0, 1.0]; when abstained is true, label is "" and score is 0.0.
 */
public interface Classify extends Family<Classify.Input, Classify.Result> {

    record Input(String text, List<NaiveBayesFit.LabeledText> examples) {}

    record Result(String label, double score, boolean abstained) {}

    static Class<? extends Operation<Input, Result>> fastest() {
        return NearestExampleClassify.class;
    }

    static Class<? extends Operation<Input, Result>> best() {
        return InlineNaiveBayesClassify.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return InlineNaiveBayesClassify.class;
    }
}
