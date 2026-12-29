package escoria.operations.support;

import escoria.protocol.ApplicationPaths;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;

/**
 * Reads the owner-editable settings used by the built-in local integrations.
 *
 * @hidden
 */
public final class ModelConfig {

    static final Path FILE = ApplicationPaths.ESCORIA_PROPERTIES;

    private final Properties values;
    private final Path file;
    private final Path root;

    private ModelConfig(Properties values, Path file, Path root) {
        this.values = values;
        this.file = file;
        this.root = root.toAbsolutePath().normalize();
    }

    /** Loads current properties from the default application root. */
    public static ModelConfig load() {
        return loadFromRoot(ApplicationPaths.ROOT);
    }

    /** Loads the settings belonging to a specific application root. */
    public static ModelConfig loadFromRoot(Path root) {
        return load(root.resolve("configuration").resolve("escoria.properties"), root);
    }

    static ModelConfig load(Path file) {
        return load(file, file.toAbsolutePath().normalize().getParent());
    }

    private static ModelConfig load(Path file, Path root) {
        Objects.requireNonNull(file, "file");
        var props = new Properties();
        try {
            if (Files.notExists(file)) {
                return new ModelConfig(props, file, root);
            }
            try (var in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                props.load(in);
            } catch (IllegalArgumentException malformed) {
                throw new IOException("Malformed Java properties", malformed);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot read model configuration " + file, failure);
        }
        return new ModelConfig(props, file, root);
    }

    static ModelConfig of(Properties values) {
        Objects.requireNonNull(values, "values");
        var copy = new Properties();
        for (String key : values.stringPropertyNames()) {
            copy.setProperty(key, values.getProperty(key));
        }
        return new ModelConfig(copy, FILE, ApplicationPaths.ROOT);
    }

    public Optional<String> get(String key) {
        String value = values.getProperty(key);
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(value.strip());
    }

    public String get(String key, String defaultValue) {
        return get(key).orElse(defaultValue);
    }

    public int getInt(String key, int defaultValue) {
        return get(key).map(v -> {
            try {
                return Integer.parseInt(v);
            } catch (NumberFormatException invalid) {
                throw new IllegalArgumentException(key + " must be an integer.", invalid);
            }
        }).orElse(defaultValue);
    }

    public String prefix(String key) {
        // A trailing space in an encoder prefix can be part of its input format.
        return values.getProperty(key, "");
    }

    public Path requirePath(String key) {
        return getPath(key).orElseThrow(() -> new IllegalStateException("Configure " + key + " in " + file));
    }

    public Optional<Path> getPath(String key) {
        return get(key).map(Path::of).map(path -> path.isAbsolute() ? path : root.resolve(path).normalize());
    }

    /** Returns {@code true} when every given path key names a nonempty regular file. */
    public boolean hasFiles(String... keys) {
        for (String key : keys) {
            final Optional<Path> path;
            try {
                path = getPath(key);
            } catch (InvalidPathException invalid) {
                return false;
            }
            if (path.isEmpty() || !Files.isRegularFile(path.get())) {
                return false;
            }
            try {
                if (Files.size(path.get()) == 0) {
                    return false;
                }
            } catch (IOException unreadable) {
                return false;
            }
        }
        return true;
    }
}
