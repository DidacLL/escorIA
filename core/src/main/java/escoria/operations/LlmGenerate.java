package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.toolkit.LlamaRuntime;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Consumer;

/**
 * Direct local text generation via {@link LlamaRuntime} (invoking the owner-configured
 * {@code llama.cpp} binary and GGUF model directly, with optional GBNF grammar constraint).
 */
public class LlmGenerate extends Operation<LlmGenerate.Input, LlmGenerate.Result> {

    public record Input(String prompt, double temperature, int maxTokens, String gbnfGrammar) {}

    public record Result(String text) {}

    public LlmGenerate(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        try {
            String response = LlamaRuntime.complete(
                input.prompt(),
                input.temperature(),
                input.maxTokens() > 0 ? input.maxTokens() : 128,
                input.gbnfGrammar()
            );
            return new Result(response);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Local LLM execution interrupted", interrupted);
        }
    }
}
