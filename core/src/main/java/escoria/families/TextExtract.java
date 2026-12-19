package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.LexicalSpanExtract;
import escoria.operations.OnnxQaExtract;
import escoria.toolkit.ModelConfig;
import escoria.toolkit.SystemResources;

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

    /** Most capable available implementation: in-process ONNX extractive QA when configured, else lexical span. */
    static Class<? extends Operation<Input, Result>> best(Core core) {
        if (ModelConfig.hasExistingPaths("qa.onnx.model", "qa.onnx.tokenizer")) {
            return OnnxQaExtract.class;
        }
        return LexicalSpanExtract.class;
    }

    /** Adaptive selector preferring ONNX QA when headroom allows, else lexical span extraction. */
    static Class<? extends Operation<Input, Result>> adaptive(Core core) {
        if (!SystemResources.isUnderLoad(1024)
            && ModelConfig.hasExistingPaths("qa.onnx.model", "qa.onnx.tokenizer")) {
            return OnnxQaExtract.class;
        }
        return LexicalSpanExtract.class;
    }
}
