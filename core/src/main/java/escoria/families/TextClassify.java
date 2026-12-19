package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.LlmClassifier;
import escoria.operations.NaiveBayesClassifier;
import escoria.operations.NearestExampleClassifier;
import escoria.toolkit.LlamaClient;

import java.util.List;

/**
 * Family for classifying text into a label using retained examples, inline examples, or a local LLM.
 */
public interface TextClassify extends Family<TextClassify.Input, TextClassify.Result> {

    record Example(String text, String label) {}

    record Input(String text, String storeName, List<Example> inlineExamples) {}

    record Result(String label, double confidence, boolean abstained) {}

    /** Fastest implementation (direct TF-IDF nearest-example lookup). */
    static Class<? extends Operation<Input, Result>> fastest() {
        return NearestExampleClassifier.class;
    }

    /** Most capable available implementation: local LLM when reachable, else Naive Bayes. */
    static Operation<Input, Result> best(Core core) {
        if (LlamaClient.isReachable()) {
            return new LlmClassifier(core);
        }
        return new NaiveBayesClassifier(core);
    }

    /** Uses local LLM if reachable, otherwise Naive Bayes. */
    static Operation<Input, Result> adaptive(Core core) {
        return best(core);
    }
}
