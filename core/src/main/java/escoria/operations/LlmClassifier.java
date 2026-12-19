package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextClassify;
import escoria.toolkit.ExampleStore;
import escoria.toolkit.LlamaRuntime;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

/**
 * Grammar-constrained local LLM classification via {@link LlamaRuntime}.
 * Uses a generated GBNF grammar to restrict decoding strictly to the labels present in the
 * retained/inline examples or {@code NONE} (abstention).
 */
public class LlmClassifier extends Operation<TextClassify.Input, TextClassify.Result>
    implements TextClassify {

    public LlmClassifier(Core core) {
        super(core);
    }

    @Override
    public TextClassify.Result execute(TextClassify.Input input, Consumer<TextClassify.Result> output) {
        List<TextClassify.Example> examples = ExampleStore.collect(input);
        var labels = new LinkedHashSet<String>();
        var prompt = new StringBuilder("Classify the text into one of the allowed labels, or NONE.\n\n");
        for (var ex : examples) {
            labels.add(ex.label());
            prompt.append("Text: \"").append(ex.text()).append("\" -> ").append(ex.label()).append('\n');
        }
        if (labels.isEmpty()) {
            return new TextClassify.Result("", 0.0, true);
        }
        var choices = new ArrayList<>(labels);
        choices.add("NONE");
        String grammar = LlamaRuntime.literalChoiceGrammar(choices);

        prompt.append("\nAllowed labels: ").append(String.join(", ", choices))
            .append("\nText: \"").append(input.text()).append("\" -> ");

        try {
            String raw = LlamaRuntime.complete(prompt.toString(), 0.0, 24, grammar).strip();
            if ("NONE".equals(raw) || !labels.contains(raw)) {
                return new TextClassify.Result("", 0.0, true);
            }
            return new TextClassify.Result(raw, 1.0, false);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("LLM classification interrupted", interrupted);
        }
    }
}
