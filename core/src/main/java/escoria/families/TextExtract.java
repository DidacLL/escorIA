package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.LexicalSpanExtract;
import escoria.operations.OnnxQaExtract;
import escoria.toolkit.ModelConfig;

/**
 * Family for extracting an answer span from a supplied context given a question.
 */
public interface TextExtract extends Family<TextExtract.Input, TextExtract.Result> {

    record Input(String context, String question) {}

    record Result(String answer, int start, int end, double score, boolean found) {}

    /** Fastest implementation (deterministic lexical sentence/span overlap). */
    static Class<? extends Operation<Input, Result>> fastest() {
        return LexicalSpanExtract.class;
    }

    /** Most capable available implementation: ONNX extractive QA when configured, else lexical span. */
    static Operation<Input, Result> best(Core core) {
        if (ModelConfig.hasExistingPaths("qa.onnx.model", "qa.onnx.tokenizer")) {
            return new OnnxQaExtract(core);
        }
        return new LexicalSpanExtract(core);
    }

    /** Adaptive selector matching {@link #best(Core)}. */
    static Operation<Input, Result> adaptive(Core core) {
        return best(core);
    }
}
