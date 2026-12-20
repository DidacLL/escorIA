package escoria.families;

import escoria.core.Describe;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.classification.InlineNaiveBayesClassify;
import escoria.operations.classification.NaiveBayesFit;
import escoria.routines.classification.NearestExampleClassifyRoutine;

import java.util.List;

/**
 * Classifies text against inline labeled examples.
 * Scores are in [0.0, 1.0]; when abstained is true, label is "" and score is 0.0.
 */
public interface Classify extends Family<Classify.Input, Classify.Result> {

    @Describe("Text to classify along with inline labeled training examples.")
    record Input(
        @Describe("Input text to classify.") String text,
        @Describe("Labeled examples defining the candidate classes.") List<NaiveBayesFit.LabeledText> examples
    ) {}

    @Describe("Predicted class label, confidence score in [0, 1], and abstention flag.")
    record Result(
        @Describe("Selected class label, or empty string when abstained.") String label,
        @Describe("Score in [0.0, 1.0] (0.0 when abstained).") double score,
        @Describe("True when no class could be chosen unambiguously.") boolean abstained
    ) {}

    static Class<? extends Operation<Input, Result>> fastest() {
        return NearestExampleClassifyRoutine.class;
    }

    static Class<? extends Operation<Input, Result>> best() {
        return InlineNaiveBayesClassify.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return InlineNaiveBayesClassify.class;
    }
}
