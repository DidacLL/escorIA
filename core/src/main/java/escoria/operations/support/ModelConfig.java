package escoria.operations.support;

import escoria.protocol.ApplicationPaths;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.StandardOpenOption;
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

    private static final String TEMPLATE = """
        # escorIA settings
        # Point to any compatible local model files or binaries without recompiling.
        #
        # Desktop text defaults
        # desktop.text.position=BOTTOM_RIGHT
        # desktop.text.color=#FFFFFF
        # desktop.text.size=24
        #
        # Dense text embedding with a compatible ONNX text encoder
        # embedding.onnx.model=
        # embedding.onnx.tokenizer=
        # embedding.onnx.queryPrefix=
        # embedding.onnx.passagePrefix=
        # embedding.onnx.maxTokens=512
        # embedding.onnx.output=last_hidden_state
        # embedding.onnx.pooling=mean
        #
        # Natural-language inference ONNX model (e.g. mDeBERTa, RoBERTa-MNLI)
        # nli.onnx.model=
        # nli.onnx.tokenizer=
        # Optional order override when the export has no usable id2label metadata.
        # nli.onnx.labels=
        # nli.onnx.maxTokens=512
        # nli.onnx.output=logits
        #
        # Extractive QA export with a classification token for no answer
        # qa.onnx.model=
        # qa.onnx.tokenizer=
        # qa.onnx.maxTokens=512
        # qa.onnx.startOutput=start_logits
        # qa.onnx.endOutput=end_logits
        # qa.onnx.noAnswerTokenIndex=0
        # qa.onnx.windowChars=1200
        # qa.onnx.overlapChars=300
        # qa.onnx.maxAnswerTokens=41
        #
        # Optional DJL native tokenizer library path (leave blank to use default DJL resolution)
        # djl.tokenizer.library=
        #
        # ONNX Runtime execution settings (provider: CPU, CUDA, or DIRECT_ML)
        onnx.provider=CPU
        onnx.threads=4
        #
        # Recognition assets
        # tesseract.tessdata=
        # tesseract.language=eng
        # vosk.model=
        """;

    private final Properties values;
    private final Path file;

    private ModelConfig(Properties values, Path file) {
        this.values = values;
        this.file = file;
    }

    /** Loads current properties, creating a documented template file if none exists yet. */
    public static ModelConfig load() {
        return load(FILE);
    }

    /** Loads the settings belonging to a specific application root. */
    public static ModelConfig loadFromRoot(Path root) {
        return load(root.resolve("configuration").resolve("escoria.properties"));
    }

    static ModelConfig load(Path file) {
        Objects.requireNonNull(file, "file");
        var props = new Properties();
        try {
            if (!Files.exists(file)) {
                Path parent = file.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                try {
                    Files.writeString(file, TEMPLATE, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
                } catch (FileAlreadyExistsException ignored) {
                    // Another operation initialized the file first.
                }
            }
            try (var in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                props.load(in);
            } catch (IllegalArgumentException malformed) {
                throw new IOException("Malformed Java properties", malformed);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot read model configuration " + file, failure);
        }
        return new ModelConfig(props, file);
    }

    static ModelConfig of(Properties values) {
        Objects.requireNonNull(values, "values");
        var copy = new Properties();
        for (String key : values.stringPropertyNames()) {
            copy.setProperty(key, values.getProperty(key));
        }
        return new ModelConfig(copy, FILE);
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
        return get(key).map(Path::of);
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
