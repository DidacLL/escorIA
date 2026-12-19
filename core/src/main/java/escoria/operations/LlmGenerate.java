package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.toolkit.LlamaClient;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Consumer;

/**
 * Direct text generation against any local {@code llama-server} configured via {@code llama.url}.
 */
public class LlmGenerate extends Operation<LlmGenerate.Input, LlmGenerate.Result> {

    public record Input(String systemPrompt, String prompt, double temperature, int maxTokens) {}

    public record Result(String text) {}

    public LlmGenerate(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        try {
            String response = LlamaClient.chat(
                input.systemPrompt(),
                input.prompt(),
                input.temperature(),
                input.maxTokens() > 0 ? input.maxTokens() : 256
            );
            return new Result(response.strip());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("LLM request interrupted", interrupted);
        }
    }
}
