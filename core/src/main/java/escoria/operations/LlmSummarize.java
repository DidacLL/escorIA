package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextSummarize;
import escoria.toolkit.LlamaRuntime;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Consumer;

/**
 * Direct local LLM summarization via {@link LlamaRuntime}.
 */
public class LlmSummarize extends Operation<TextSummarize.Input, TextSummarize.Result>
    implements TextSummarize {

    public LlmSummarize(Core core) {
        super(core);
    }

    @Override
    public TextSummarize.Result execute(TextSummarize.Input input, Consumer<TextSummarize.Result> output) {
        int sentences = input.maxSentences() > 0 ? input.maxSentences() : 3;
        String prompt = "Summarize the following text faithfully in at most " + sentences
            + " sentences without adding unsupported claims.\n\nText:\n"
            + input.text() + "\n\nSummary:\n";
        try {
            String summary = LlamaRuntime.complete(prompt, 0.1, 192);
            return new TextSummarize.Result(summary);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("LLM summarization interrupted", interrupted);
        }
    }
}
