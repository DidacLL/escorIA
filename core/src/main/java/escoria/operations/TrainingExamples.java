package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextClassify;
import escoria.protocol.ApplicationPaths;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Retains owner-supplied labeled text examples under {@code <escoria.root>/information/examples/}
 * so classification Operations can reuse accumulated examples and corrections across sessions.
 */
public class TrainingExamples extends Operation<TrainingExamples.Input, TrainingExamples.Result> {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final Object STORE_LOCK = new Object();

    public enum Action { ADD, LIST, CLEAR }

    public record Input(Action action, String storeName, String text, String label) {}

    public record Result(String storeName, int count, List<TextClassify.Example> examples) {}

    public TrainingExamples(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        String store = (input.storeName() == null || input.storeName().isBlank()) ? "default" : input.storeName().strip();
        synchronized (STORE_LOCK) {
            try {
                return switch (input.action()) {
                    case LIST -> {
                        var examples = loadExamples(store);
                        yield new Result(store, examples.size(), examples);
                    }
                    case ADD -> {
                        if (input.text() == null || input.text().isBlank() || input.label() == null || input.label().isBlank()) {
                            throw new IllegalArgumentException("ADD requires non-blank text and label.");
                        }
                        var examples = new ArrayList<>(loadExamples(store));
                        examples.add(new TextClassify.Example(input.text(), input.label().strip()));
                        saveExamples(store, examples);
                        yield new Result(store, examples.size(), List.copyOf(examples));
                    }
                    case CLEAR -> {
                        Files.deleteIfExists(storePath(store));
                        yield new Result(store, 0, List.of());
                    }
                };
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }
    }

    public static List<TextClassify.Example> loadExamples(String storeName) throws IOException {
        synchronized (STORE_LOCK) {
            if (storeName == null || storeName.isBlank()) {
                return List.of();
            }
            Path path = storePath(storeName);
            if (!Files.isRegularFile(path)) {
                return List.of();
            }
            TextClassify.Example[] loaded = JSON.readValue(path.toFile(), TextClassify.Example[].class);
            return loaded == null ? List.of() : List.of(loaded);
        }
    }

    private static void saveExamples(String storeName, List<TextClassify.Example> examples) throws IOException {
        Path path = storePath(storeName);
        Files.createDirectories(path.getParent());
        JSON.writerWithDefaultPrettyPrinter().writeValue(path.toFile(), examples);
    }

    private static Path storePath(String storeName) {
        String safe = storeName.replaceAll("[^a-zA-Z0-9._-]", "_");
        return ApplicationPaths.INFORMATION.resolve("examples").resolve(safe + ".json");
    }
}
