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
        # escorIA Core settings
        # Point to compatible local models, binaries, and shared runtime options without recompiling.
        #
        # --- ONNX Runtime ---
        # Execution accelerator: Hardware backend used for local ONNX models (CPU works everywhere; CUDA or DirectML use a compatible GPU). [CPU | CUDA | DIRECT_ML]
        onnx.provider=CPU
        # CPU worker threads: Number of CPU threads allocated per local ONNX inference session. (1..64)
        onnx.threads=4
        #
        # --- Desktop Text Overlay ---
        # Overlay screen position: Default corner or center where floating desktop text notices appear. [TOP_LEFT | TOP_RIGHT | BOTTOM_LEFT | BOTTOM_RIGHT | CENTER]
        # desktop.text.position=BOTTOM_RIGHT
        # Overlay text color: Foreground color used for floating desktop text notices. (#RRGGBB)
        # desktop.text.color=#FFFFFF
        # Overlay font size (pt): Point size of floating desktop text notices. (8..96)
        # desktop.text.size=24
        #
        # --- OCR & Speech Recognition ---
        # Tesseract OCR data folder: Folder containing .traineddata language files for offline image/document OCR. (folder)
        # tesseract.tessdata=
        # Default OCR language: Tesseract language code (for example eng, cat, spa, or eng+spa).
        # tesseract.language=eng
        # Vosk speech model folder: Folder containing an unpacked Vosk model for offline speech-to-text recognition. (folder)
        # vosk.model=
        #
        # --- Text Embedding Model (ONNX) ---
        # Embedding model file: Path to a local .onnx text encoder used for semantic similarity, ranking, and clustering. (file)
        # embedding.onnx.model=
        # Embedding tokenizer: Path to the matching HuggingFace tokenizer.json file. (file)
        # embedding.onnx.tokenizer=
        #
        # --- Evidence & NLI Model (ONNX) ---
        # NLI model file: Path to a local .onnx natural-language inference model (e.g. mDeBERTa, RoBERTa-MNLI) for evidence verification. (file)
        # nli.onnx.model=
        # NLI tokenizer: Path to the matching HuggingFace tokenizer.json file. (file)
        # nli.onnx.tokenizer=
        #
        # --- Question Answering Model (ONNX) ---
        # QA model file: Path to a local .onnx extractive question-answering model for locating answer spans inside text. (file)
        # qa.onnx.model=
        # QA tokenizer: Path to the matching HuggingFace tokenizer.json file. (file)
        # qa.onnx.tokenizer=
        #
        # --- Advanced: ONNX Model Tuning ---
        # Query prefix: Optional text prepended to search queries (for models such as E5 or BGE).
        # embedding.onnx.queryPrefix=
        # Passage prefix: Optional text prepended to indexed passages before encoding.
        # embedding.onnx.passagePrefix=
        # Embedding max tokens: Maximum sequence token length for the embedding encoder. (16..8192)
        # embedding.onnx.maxTokens=512
        # Embedding output tensor: ONNX output node name read for token embeddings.
        # embedding.onnx.output=last_hidden_state
        # Token pooling strategy: How token embeddings are combined into a single vector. [mean | cls]
        # embedding.onnx.pooling=mean
        # NLI label order override: Comma-separated label order when the export has no usable id2label metadata.
        # nli.onnx.labels=
        # NLI max tokens: Maximum combined premise + hypothesis token length. (16..4096)
        # nli.onnx.maxTokens=512
        # NLI output tensor: ONNX output node name for classification logits.
        # nli.onnx.output=logits
        # QA max tokens: Maximum token length per question + context window. (32..4096)
        # qa.onnx.maxTokens=512
        # QA start-logits tensor: ONNX output node name for answer span start scores.
        # qa.onnx.startOutput=start_logits
        # QA end-logits tensor: ONNX output node name for answer span end scores.
        # qa.onnx.endOutput=end_logits
        # QA no-answer token index: Token index representing the unanswerable/CLS score. (0..512)
        # qa.onnx.noAnswerTokenIndex=0
        # QA sliding window (chars): Character window size used when scanning long documents. (100..10000)
        # qa.onnx.windowChars=1200
        # QA window overlap (chars): Character overlap between consecutive document windows. (0..5000)
        # qa.onnx.overlapChars=300
        # QA max answer tokens: Upper limit on the length of an extracted answer span. (1..512)
        # qa.onnx.maxAnswerTokens=41
        # Custom tokenizer native library: Optional path to a custom DJL native tokenizer library. (file)
        # djl.tokenizer.library=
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

    /** Creates the documented {@code escoria.properties} template if absent without failing on existing malformed files. */
    public static void ensureTemplate(Path root) throws IOException {
        Path file = root.resolve("configuration").resolve("escoria.properties");
        if (Files.exists(file)) {
            return;
        }
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try {
            Files.writeString(file, TEMPLATE, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        } catch (FileAlreadyExistsException ignored) {
            // Another process or operation initialized the file first.
        }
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
