package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.LlmClassifier;
import escoria.operations.NaiveBayesClassifier;
import escoria.operations.NearestExampleClassifier;
import escoria.toolkit.LlamaRuntime;
import escoria.toolkit.SystemResources;

import java.util.List;

/**
 * Family for classifying text into a label using retained examples, inline examples, or
 * grammar-constrained local LLM inference.
 */
public interface TextClassify extends Family<TextClassify.Input, TextClassify.Result> {

    record Example(String text, String label) {}

    record Input(String text, String storeName, List<Example> inlineExamples) {}

    record Result(String label, double confidence, boolean abstained) {}

    /** Fastest implementation (direct TF-IDF nearest-example lookup). */
    static Class<? extends Operation<Input, Result>> fastest() {
        return NearestExampleClassifier.class;
    }

    /** Most capable available implementation: grammar-constrained local LLM when configured, else Naive Bayes. */
    static Class<? extends Operation<Input, Result>> best(Core core) {
        if (LlamaRuntime.isConfigured()) {
            return LlmClassifier.class;
        }
        return NaiveBayesClassifier.class;
    }

    /** Adaptive selector: uses local LLM when configured with memory/CPU headroom, else Naive Bayes. */
    static Class<? extends Operation<Input, Result>> adaptive(Core core) {
        if (!SystemResources.isUnderLoad(1536) && LlamaRuntime.isConfigured()) {
            return LlmClassifier.class;
        }
        return NaiveBayesClassifier.class;
    }
}
