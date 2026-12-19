package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextClassify;
import escoria.toolkit.LlamaClient;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Classification using any local {@code llama-server}, constrained to the labels present
 * in the retained and/or inline examples (or abstaining if none fits).
 */
public class LlmClassifier extends Operation<TextClassify.Input, TextClassify.Result>
    implements TextClassify {

    public LlmClassifier(Core core) {
        super(core);
    }

    @Override
    public TextClassify.Result execute(TextClassify.Input input, Consumer<TextClassify.Result> output) {
        List<TextClassify.Example> examples = NearestExampleClassifier.collectExamples(input);
        var labels = new LinkedHashSet<String>();
        var prompt = new StringBuilder();
        for (var ex : examples) {
            labels.add(ex.label());
            prompt.append("Example: \"").append(ex.text()).append("\" -> ").append(ex.label()).append('\n');
        }
        if (labels.isEmpty()) {
            return new TextClassify.Result("", 0.0, true);
        }
        prompt.append("\nAllowed labels: ").append(String.join(", ", labels))
            .append(", NONE\nText to classify: \"").append(input.text()).append("\"\nAnswer with one label only:");

        try {
            String raw = LlamaClient.chat(
                "Classify the text into exactly one of the allowed labels, or reply NONE if none fits. Reply with the label only.",
                prompt.toString(),
                0.0,
                32
            ).strip();

            String normalized = raw.toLowerCase(Locale.ROOT);
            for (String label : labels) {
                if (normalized.equals(label.toLowerCase(Locale.ROOT))
                    || normalized.contains(label.toLowerCase(Locale.ROOT))) {
                    return new TextClassify.Result(label, 1.0, false);
                }
            }
            return new TextClassify.Result("", 0.0, true);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("LLM classification interrupted", interrupted);
        }
    }
}
