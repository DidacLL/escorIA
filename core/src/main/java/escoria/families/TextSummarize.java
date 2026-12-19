package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.ExtractiveSummarize;
import escoria.operations.LlmSummarize;
import escoria.toolkit.LlamaClient;

/**
 * Family for reducing a text to a concise summary (extractive or abstractive).
 */
public interface TextSummarize extends Family<TextSummarize.Input, TextSummarize.Result> {

    record Input(String text, int maxSentences) {}

    record Result(String summary) {}

    /** Fastest implementation (TF-IDF extractive sentence selection preserving original wording). */
    static Class<? extends Operation<Input, Result>> fastest() {
        return ExtractiveSummarize.class;
    }

    /** Most capable available implementation: local LLM when reachable, else extractive summary. */
    static Operation<Input, Result> best(Core core) {
        if (LlamaClient.isReachable()) {
            return new LlmSummarize(core);
        }
        return new ExtractiveSummarize(core);
    }

    /** Adaptive selector preferring extractive summary when LLM server is unavailable. */
    static Operation<Input, Result> adaptive(Core core) {
        return best(core);
    }
}
