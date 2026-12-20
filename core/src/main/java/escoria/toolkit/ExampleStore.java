package escoria.toolkit;

import escoria.families.TextClassify;
import escoria.protocol.ApplicationPaths;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Optional Developer Toolkit helper for persisting owner-supplied labeled text examples under
 * {@code <escoria.root>/information/examples/}.
 *
 * <p>Used by the owner's example editor Operation and by Routines that load examples
 * before calling a classifier.
 */
public final class ExampleStore {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final Object LOCK = new Object();

    private ExampleStore() {}

    /** Loads all retained examples from {@code storeName}, or an empty list if none exist yet. */
    public static List<TextClassify.Example> load(String storeName) throws IOException {
        synchronized (LOCK) {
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

    /** Resolves the name shown to the owner, including the shared default. */
    public static String name(String storeName) {
        return storeName == null || storeName.isBlank() ? "default" : storeName.strip();
    }

    private static Path storePath(String storeName) {
        return ApplicationPaths.INFORMATION.resolve("examples").resolve(name(storeName) + ".json");
    }
}
