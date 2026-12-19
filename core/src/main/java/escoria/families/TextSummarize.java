package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.ExtractiveSummarize;
import escoria.operations.LlmSummarize;
import escoria.toolkit.LlamaRuntime;
import escoria.toolkit.SystemResources;

/**
 * Family for reducing a text to a concise summary (extractive or local-LLM abstractive).
 */
public interface TextSummarize extends Family<TextSummarize.Input, TextSummarize.Result> {

    record Input(String text, int maxSentences) {}

    record Result(String summary) {}

    /** Fastest implementation (TF-IDF extractive sentence selection preserving original wording). */
    static Class<? extends Operation<Input, Result>> fastest() {
        return ExtractiveSummarize.class;
    }

    /** Most capable available implementation: local LLM when configured, else extractive summary. */
    static Class<? extends Operation<Input, Result>> best(Core core) {
        if (LlamaRuntime.isConfigured()) {
            return LlmSummarize.class;
        }
        return ExtractiveSummarize.class;
    }

    /** Adaptive selector preferring local LLM when headroom allows, else extractive summary. */
    static Class<? extends Operation<Input, Result>> adaptive(Core core) {
        if (!SystemResources.isUnderLoad(1536) && LlamaRuntime.isConfigured()) {
            return LlmSummarize.class;
        }
        return ExtractiveSummarize.class;
    }
}
