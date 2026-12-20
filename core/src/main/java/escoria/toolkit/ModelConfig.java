package escoria.toolkit;

import escoria.protocol.ApplicationPaths;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Properties;

/**
 * Simple owner-editable model and runtime path configuration stored at
 * {@code <escoria.root>/configuration/models.properties}.
 *
 * <p>Operations read paths directly from this file so the owner can point to or swap local
 * ONNX models, Tesseract {@code tessdata} directories, or Vosk models
 * without recompiling.
 */
public final class ModelConfig {

    public static final Path FILE = ApplicationPaths.CONFIGURATION.resolve("models.properties");

    private static final String TEMPLATE = """
        # escorIA local computational resources configuration
        # Point to any compatible local model files or binaries without recompiling.
        #
        # Dense text embedding ONNX model (e.g. E5, BGE, MiniLM, GTE)
        # embedding.onnx.model=
        # embedding.onnx.tokenizer=
        # embedding.onnx.queryPrefix=
        # embedding.onnx.passagePrefix=
        # embedding.onnx.maxTokens=512
        #
        # Natural-language inference ONNX model (e.g. mDeBERTa, RoBERTa-MNLI)
        # nli.onnx.model=
        # nli.onnx.tokenizer=
        # Optional order override when the export has no usable id2label metadata.
        # nli.onnx.labels=
        # nli.onnx.maxTokens=512
        #
        # Extractive QA ONNX model (e.g. XLM-R, MiniLM, DeBERTa SQuAD)
        # qa.onnx.model=
        # qa.onnx.tokenizer=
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

    private ModelConfig() {}

    /** Loads current properties, creating a documented template file if none exists yet. */
    public static Properties load() {
        var props = new Properties();
        try {
            if (!Files.exists(FILE)) {
                Files.createDirectories(FILE.getParent());
                try {
                    Files.writeString(FILE, TEMPLATE, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
                } catch (FileAlreadyExistsException ignored) {
                    // Another operation initialized the file first.
                }
            }
            try (var in = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                props.load(in);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot read model configuration " + FILE, failure);
        }
        return props;
    }

    public static Optional<String> get(String key) {
        String value = load().getProperty(key);
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(value.strip());
    }

    public static String get(String key, String defaultValue) {
        return get(key).orElse(defaultValue);
    }

    public static int getInt(String key, int defaultValue) {
        return get(key).map(v -> {
            try {
                return Integer.parseInt(v);
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }).orElse(defaultValue);
    }

    public static Optional<Path> getPath(String key) {
        return get(key).map(Path::of);
    }

    /** Returns {@code true} when every given path key names an existing regular file. */
    public static boolean hasFiles(String... keys) {
        for (String key : keys) {
            var path = getPath(key);
            if (path.isEmpty() || !Files.isRegularFile(path.get())) {
                return false;
            }
        }
        return true;
    }
}
