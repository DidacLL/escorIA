package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextClassify;
import escoria.toolkit.ExampleStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.function.Consumer;

/**
 * Manages owner-supplied labeled text examples persisted via {@link ExampleStore}, allowing
 * classification Operations to improve from retained examples and corrections across sessions.
 */
public class TrainingExamples extends Operation<TrainingExamples.Input, TrainingExamples.Result> {

    public enum Action { ADD, LIST, CLEAR }

    public record Input(Action action, String storeName, String text, String label) {}

    public record Result(String storeName, int count, List<TextClassify.Example> examples) {}

    public TrainingExamples(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        String store = (input.storeName() == null || input.storeName().isBlank())
            ? "default"
            : input.storeName().strip();
        try {
            return switch (input.action()) {
                case LIST -> {
                    var examples = ExampleStore.load(store);
                    yield new Result(store, examples.size(), examples);
                }
                case ADD -> {
                    if (input.text() == null || input.text().isBlank()
                        || input.label() == null || input.label().isBlank()) {
                        throw new IllegalArgumentException("ADD requires non-blank text and label.");
                    }
                    var updated = ExampleStore.add(store, input.text(), input.label().strip());
                    yield new Result(store, updated.size(), updated);
                }
                case CLEAR -> {
                    ExampleStore.clear(store);
                    yield new Result(store, 0, List.of());
                }
            };
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
