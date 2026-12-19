package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextSummarize;
import escoria.toolkit.LlamaClient;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Consumer;

/**
 * Abstractive summarization using any local {@code llama-server}.
 */
public class LlmSummarize extends Operation<TextSummarize.Input, TextSummarize.Result>
    implements TextSummarize {

    public LlmSummarize(Core core) {
        super(core);
    }

    @Override
    public TextSummarize.Result execute(TextSummarize.Input input, Consumer<TextSummarize.Result> output) {
        int sentences = input.maxSentences() > 0 ? input.maxSentences() : 3;
        String prompt = "Summarize the following text in at most " + sentences
            + " sentences, preserving facts accurately:\n\n" + input.text();
        try {
            String summary = LlamaClient.chat(
                "Write concise, faithful summaries without adding unsupported claims.",
                prompt,
                0.1,
                256
            );
            return new TextSummarize.Result(summary.strip());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("LLM summarization interrupted", interrupted);
        }
    }
}
