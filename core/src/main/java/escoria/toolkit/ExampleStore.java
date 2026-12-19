package escoria.toolkit;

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

/**
 * Optional Developer Toolkit helper for persisting owner-supplied labeled text examples under
 * {@code <escoria.root>/information/examples/}.
 *
 * <p>Decouples example storage from individual classification Operations so
 * {@link escoria.operations.TrainingExamples}, {@link escoria.operations.NearestExampleClassifier},
 * {@link escoria.operations.NaiveBayesClassifier}, and {@link escoria.operations.LlmClassifier}
 * remain completely independent.
 */
public final class ExampleStore {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final Object LOCK = new Object();

    private ExampleStore() {}

    /** Loads all retained examples from {@code storeName}, or an empty list if none exist yet. */
    public static List<TextClassify.Example> load(String storeName) throws IOException {
        synchronized (LOCK) {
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

    /** Appends a labeled example to {@code storeName} and returns the updated list. */
    public static List<TextClassify.Example> add(String storeName, String text, String label) throws IOException {
        synchronized (LOCK) {
            var examples = new ArrayList<>(load(storeName));
            examples.add(new TextClassify.Example(text, label));
            Path path = storePath(storeName);
            Files.createDirectories(path.getParent());
            JSON.writerWithDefaultPrettyPrinter().writeValue(path.toFile(), examples);
            return List.copyOf(examples);
        }
    }

    /** Removes the persisted example file for {@code storeName} if present. */
    public static void clear(String storeName) throws IOException {
        synchronized (LOCK) {
            Files.deleteIfExists(storePath(storeName));
        }
    }

    /** Combines retained examples from {@code input.storeName()} with any {@code input.inlineExamples()}. */
    public static List<TextClassify.Example> collect(TextClassify.Input input) {
        var all = new ArrayList<TextClassify.Example>();
        try {
            all.addAll(load(input.storeName()));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        if (input.inlineExamples() != null) {
            all.addAll(input.inlineExamples());
        }
        return all;
    }

    private static Path storePath(String storeName) {
        String safe = storeName.strip().replaceAll("[^a-zA-Z0-9._-]", "_");
        return ApplicationPaths.INFORMATION.resolve("examples").resolve(safe + ".json");
    }
}
