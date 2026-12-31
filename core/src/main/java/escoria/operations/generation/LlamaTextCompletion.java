package escoria.operations.generation;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.operations.support.LlamaSupport;
import escoria.operations.support.ModelConfig;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;

/** Continues caller-supplied text with the configured local llama.cpp model. */
@Describe(title = "Local Text Completion", advanced = true,
    value = "Continues text using the configured local llama.cpp model and settings.")
public class LlamaTextCompletion extends Operation<LlamaTextCompletion.Input, String> {

    @Describe("Text to continue and maximum number of generated tokens.")
    public record Input(
        @Describe("Text supplied by the caller, passed directly to the native completion runtime.") String text,
        @Describe("Maximum number of tokens to generate.") int maxTokens
    ) {}

    public LlamaTextCompletion(Core core) {
        super(core);
    }

    @Override
    protected String execute(Input input, Consumer<String> output) {
        if (input == null) throw new IllegalArgumentException("Input is required.");
        var request = LlamaSupport.Request.of(input.text(), input.maxTokens());
        try {
            return LlamaSupport.generate(ModelConfig.loadFromRoot(core.getRoot()), request).text();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new CancellationException("Local text completion interrupted.");
        } catch (IOException failure) {
            throw new UncheckedIOException("Local text completion failed: " + failure.getMessage(), failure);
        }
    }
}
