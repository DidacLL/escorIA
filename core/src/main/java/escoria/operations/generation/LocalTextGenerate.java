package escoria.operations.generation;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.operations.support.LlamaSupport;
import escoria.operations.support.ModelConfig;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Consumer;

/** A direct local text completion using the owner's configured llama.cpp model. */
@Describe(title = "Local Text Generation", category = "Text", value = "Generate text from a prompt using a configured local llama.cpp model.")
public class LocalTextGenerate extends Operation<LocalTextGenerate.Input, String> {

    public record Input(
        @Describe("Prompt to complete.") String prompt,
        @Describe("Maximum generated tokens (defaults to 256).") Integer maxTokens,
        @Describe("Context window override, or leave blank for configuration.") Integer contextSize,
        @Describe("Optional sampling temperature.") Double temperature,
        @Describe("Optional random seed.") Integer seed
    ) {}

    public LocalTextGenerate(Core core) {
        super(core);
    }

    @Override
    protected String execute(Input input, Consumer<String> output) {
        if (input == null) throw new IllegalArgumentException("Input is required.");
        var request = new LlamaSupport.Request(input.prompt(),
            input.maxTokens() == null ? 256 : input.maxTokens(),
            input.contextSize() == null ? 0 : input.contextSize(),
            input.temperature(), input.seed(), null);
        try {
            return LlamaSupport.generate(ModelConfig.loadFromRoot(core.getRoot()), request).text();
        } catch (IOException failure) {
            throw new UncheckedIOException("Local text generation failed.", failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(interrupted);
        }
    }
}
