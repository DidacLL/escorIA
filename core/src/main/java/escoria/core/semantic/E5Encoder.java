package escoria.core.semantic;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import com.fasterxml.jackson.databind.JsonNode;
import escoria.callable.semantic.E5Role;
import escoria.core.PlanDSettings;
import escoria.core.Settings;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Lazy, thread-safe optional multilingual-e5-small ONNX + DJL HuggingFace tokenizer encoder. */
public final class E5Encoder implements AutoCloseable {
    private static final int DIMENSIONS = 384;
    private static final int MAX_TOKENS = 512;
    private static final double NORM_TOLERANCE = 1e-4;
    private static final List<String> MODEL_CANDIDATES = List.of(
            "model_quantized.onnx",
            "onnx/model_quantized.onnx",
            "e5.onnx");
    private static final List<String> WINDOWS_CPU_DLLS = List.of(
            "libwinpthread-1.dll",
            "libgcc_s_seh-1.dll",
            "libstdc++-6.dll",
            "tokenizers.dll");
    private static final String WINDOWS_NATIVE_RESOURCE_PREFIX = "/native/lib/win-x86_64/cpu/";

    private final Settings settings;
    private final Path nativeStagingRoot;
    private final Object lock = new Object();

    private boolean initialized;
    private boolean closed;
    private OrtEnvironment environment;
    private OrtSession.SessionOptions sessionOptions;
    private OrtSession session;
    private HuggingFaceTokenizer tokenizer;
    private boolean includeTokenTypeIds;

    public E5Encoder(Settings settings) {
        this(settings, null);
    }

    public E5Encoder(Settings settings, Path nativeStagingRoot) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.nativeStagingRoot = nativeStagingRoot == null ? null : nativeStagingRoot.toAbsolutePath().normalize();
    }

    public Optional<String> unavailabilityReason() {
        return resolveConfig().error();
    }

    public float[] encode(String text, E5Role role) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(role, "role");
        if (text.isBlank()) {
            throw new IllegalArgumentException("Text to encode must not be blank");
        }
        String prefixed = (role == E5Role.QUERY ? "query: " : "passage: ") + text;

        synchronized (lock) {
            if (closed) {
                throw new IllegalStateException("E5Encoder is closed");
            }
            ensureInitialized();

            Encoding encoding = tokenizer.encode(prefixed);
            long[] ids = encoding.getIds();
            if (ids.length > MAX_TOKENS) {
                throw new IllegalArgumentException("Input exceeds " + MAX_TOKENS + " E5 tokens: " + ids.length);
            }
            long[] mask = encoding.getAttentionMask();
            if (mask.length != ids.length) {
                throw new IllegalStateException("Tokenizer attention mask length mismatch: "
                        + mask.length + " vs " + ids.length);
            }

            try (var inputIds = OnnxTensor.createTensor(environment, new long[][]{ids});
                 var attentionMask = OnnxTensor.createTensor(environment, new long[][]{mask});
                 var tokenTypeIds = includeTokenTypeIds
                         ? OnnxTensor.createTensor(environment, new long[][]{encoding.getTypeIds()})
                         : null) {
                Map<String, OnnxTensor> inputs = new HashMap<>();
                inputs.put("input_ids", inputIds);
                inputs.put("attention_mask", attentionMask);
                if (tokenTypeIds != null) {
                    inputs.put("token_type_ids", tokenTypeIds);
                }
                try (OrtSession.Result result = session.run(inputs)) {
                    var output = result.get("last_hidden_state")
                            .orElseThrow(() -> new IllegalStateException("Missing 'last_hidden_state' output"));
                    Object rawValue = output.getValue();
                    if (!(rawValue instanceof float[][][] batch) || batch.length != 1) {
                        throw new IllegalStateException("Unexpected 'last_hidden_state' tensor shape");
                    }
                    float[][] states = batch[0];
                    if (states.length != ids.length) {
                        throw new IllegalStateException("Unexpected sequence length: " + states.length);
                    }
                    return meanPoolAndNormalize(states, mask);
                }
            } catch (OrtException e) {
                throw new IllegalStateException("ONNX Runtime inference failed: " + e.getMessage(), e);
            }
        }
    }

    @Override
    public void close() {
        synchronized (lock) {
            closed = true;
            initialized = false;
            RuntimeException failure = null;
            if (session != null) {
                try {
                    session.close();
                } catch (Exception e) {
                    failure = recordCloseFailure(failure, e);
                } finally {
                    session = null;
                }
            }
            if (tokenizer != null) {
                try {
                    tokenizer.close();
                } catch (Exception e) {
                    failure = recordCloseFailure(failure, e);
                } finally {
                    tokenizer = null;
                }
            }
            if (sessionOptions != null) {
                try {
                    sessionOptions.close();
                } catch (Exception e) {
                    failure = recordCloseFailure(failure, e);
                } finally {
                    sessionOptions = null;
                }
            }
            if (failure != null) {
                throw failure;
            }
        }
    }

    private void ensureInitialized() {
        if (initialized) {
            return;
        }
        ResolvedConfig resolved = resolveConfig();
        if (resolved.error().isPresent()) {
            throw new IllegalStateException(resolved.error().get());
        }

        Config config = resolved.config();
        prepareWindowsNativeTokenizer(nativeStagingRoot);

        OrtSession.SessionOptions createdOptions = null;
        HuggingFaceTokenizer createdTokenizer = null;
        OrtSession createdSession = null;
        try {
            OrtEnvironment env = OrtEnvironment.getEnvironment();
            createdOptions = new OrtSession.SessionOptions();
            createdOptions.setIntraOpNumThreads(config.threads());
            createdOptions.setInterOpNumThreads(1);
            createdOptions.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
            createdOptions.addConfigEntry("session.intra_op.allow_spinning", "0");

            createdTokenizer = HuggingFaceTokenizer.builder()
                    .optTokenizerPath(config.tokenizerPath())
                    .optTruncation(false)
                    .optPadding(false)
                    .optAddSpecialTokens(true)
                    .build();

            createdSession = env.createSession(config.modelPath().toString(), createdOptions);
            var inputNames = createdSession.getInputNames();
            if (!inputNames.contains("input_ids") || !inputNames.contains("attention_mask")) {
                throw new IllegalStateException("E5 ONNX graph is missing required inputs: " + inputNames);
            }
            if (!createdSession.getOutputNames().contains("last_hidden_state")) {
                throw new IllegalStateException("E5 ONNX graph is missing 'last_hidden_state' output: "
                        + createdSession.getOutputNames());
            }

            this.environment = env;
            this.sessionOptions = createdOptions;
            this.tokenizer = createdTokenizer;
            this.session = createdSession;
            this.includeTokenTypeIds = inputNames.contains("token_type_ids");
            this.initialized = true;
        } catch (IOException | OrtException | RuntimeException | Error failure) {
            if (createdSession != null) {
                try {
                    createdSession.close();
                } catch (Exception closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
            if (createdTokenizer != null) {
                try {
                    createdTokenizer.close();
                } catch (Exception closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
            if (createdOptions != null) {
                try {
                    createdOptions.close();
                } catch (Exception closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
            if (failure instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (failure instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Failed to initialize E5Encoder: " + failure.getMessage(), failure);
        }
    }

    public static Path prepareWindowsNativeTokenizer(Path stagingRoot) {
        String osName = System.getProperty("os.name", "");
        if (!osName.toLowerCase(Locale.ROOT).startsWith("windows")) {
            return null;
        }
        String offlineEnv = System.getenv("DJL_OFFLINE");
        String offlineProp = System.getProperty("ai.djl.offline");
        if ((offlineEnv == null || offlineEnv.isBlank()) && (offlineProp == null || offlineProp.isBlank())) {
            System.setProperty("ai.djl.offline", "true");
        }

        String envOverride = System.getenv("RUST_LIBRARY_PATH");
        if (envOverride != null && !envOverride.isBlank()) {
            Path envPath = validateTokenizersDllOverride(envOverride, "RUST_LIBRARY_PATH environment variable");
            return envPath;
        }

        String propOverride = System.getProperty("RUST_LIBRARY_PATH");
        if (propOverride != null && !propOverride.isBlank() && isTokenizersDllFile(propOverride)) {
            return Path.of(propOverride).toAbsolutePath().normalize();
        }

        Optional<String> command = ProcessHandle.current().info().command();
        if (command.isPresent()) {
            try {
                Path exeDir = Path.of(command.get()).toAbsolutePath().normalize().getParent();
                if (exeDir != null) {
                    for (Path candidate : List.of(
                            exeDir.resolve("app").resolve("native-tokenizer").resolve("tokenizers.dll"),
                            exeDir.resolve("native-tokenizer").resolve("tokenizers.dll"))) {
                        if (Files.isRegularFile(candidate)) {
                            Path normalized = candidate.toAbsolutePath().normalize();
                            System.setProperty("RUST_LIBRARY_PATH", normalized.toString());
                            return normalized;
                        }
                    }
                }
            } catch (InvalidPathException ignored) {
                // Fall back to classpath extraction.
            }
        }

        Path targetDir = stagingRoot != null
                ? stagingRoot
                : Path.of(System.getProperty("java.io.tmpdir"), "escoria-native-tokenizer").toAbsolutePath().normalize();
        try {
            Files.createDirectories(targetDir);
            for (String dll : WINDOWS_CPU_DLLS) {
                stageDllResource(targetDir, dll);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to stage Windows native tokenizer DLLs in " + targetDir + ": "
                    + e.getMessage(), e);
        }
        Path tokenizersDll = targetDir.resolve("tokenizers.dll").toAbsolutePath().normalize();
        System.setProperty("RUST_LIBRARY_PATH", tokenizersDll.toString());
        return tokenizersDll;
    }

    private static Path validateTokenizersDllOverride(String rawPath, String source) {
        if (!isTokenizersDllFile(rawPath)) {
            throw new IllegalStateException(source + " must point to a tokenizers.dll file, got: " + rawPath);
        }
        return Path.of(rawPath).toAbsolutePath().normalize();
    }

    private static boolean isTokenizersDllFile(String rawPath) {
        try {
            Path path = Path.of(rawPath);
            Path fileName = path.getFileName();
            return Files.isRegularFile(path)
                    && fileName != null
                    && "tokenizers.dll".equals(fileName.toString());
        } catch (InvalidPathException e) {
            return false;
        }
    }

    private static void stageDllResource(Path targetDir, String dll) throws IOException {
        String resourcePath = WINDOWS_NATIVE_RESOURCE_PREFIX + dll;
        byte[] bytes;
        try (InputStream stream = E5Encoder.class.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled native library resource: " + resourcePath);
            }
            bytes = stream.readAllBytes();
        }
        Path target = targetDir.resolve(dll);
        if (Files.isRegularFile(target) && Files.size(target) == bytes.length) {
            return;
        }
        Path temp = Files.createTempFile(targetDir, dll + ".", ".tmp");
        try {
            Files.write(temp, bytes);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static float[] meanPoolAndNormalize(float[][] states, long[] mask) {
        double[] pooled = new double[DIMENSIONS];
        long maskCount = 0;
        for (int i = 0; i < states.length; i++) {
            float[] tokenHidden = states[i];
            if (tokenHidden == null || tokenHidden.length != DIMENSIONS) {
                throw new IllegalStateException("Expected hidden size " + DIMENSIONS + ", got "
                        + (tokenHidden == null ? "null" : tokenHidden.length));
            }
            if (mask[i] == 1L) {
                maskCount++;
                for (int j = 0; j < DIMENSIONS; j++) {
                    pooled[j] += tokenHidden[j];
                }
            }
        }
        if (maskCount <= 0) {
            throw new IllegalStateException("Attention mask has zero active tokens");
        }
        double sumSquares = 0.0;
        for (int j = 0; j < DIMENSIONS; j++) {
            pooled[j] /= maskCount;
            sumSquares += pooled[j] * pooled[j];
        }
        double norm = Math.sqrt(sumSquares);
        if (!Double.isFinite(norm) || norm <= 0.0) {
            throw new IllegalStateException("Invalid E5 pooled vector norm: " + norm);
        }

        float[] vector = new float[DIMENSIONS];
        double floatSumSquares = 0.0;
        for (int j = 0; j < DIMENSIONS; j++) {
            float component = (float) (pooled[j] / norm);
            if (!Float.isFinite(component)) {
                throw new IllegalStateException("Non-finite E5 vector component at index " + j);
            }
            vector[j] = component;
            floatSumSquares += (double) component * component;
        }
        double floatNorm = Math.sqrt(floatSumSquares);
        if (!Double.isFinite(floatNorm) || Math.abs(floatNorm - 1.0) > NORM_TOLERANCE) {
            throw new IllegalStateException("Normalized E5 vector norm out of tolerance: " + floatNorm);
        }
        return vector;
    }

    private ResolvedConfig resolveConfig() {
        JsonNode effective = settings.effective(PlanDSettings.ENCODER_E5);
        if (effective == null || effective.isNull() || !effective.isObject()) {
            return ResolvedConfig.errorOf("Settings for '" + PlanDSettings.ENCODER_E5 + "' are invalid");
        }
        if (!effective.path("enabled").asBoolean(false)) {
            return ResolvedConfig.errorOf("E5 encoder is disabled in settings");
        }
        int threads = effective.path("threads").asInt(0);
        if (threads < 1) {
            return ResolvedConfig.errorOf("E5 encoder threads must be >= 1");
        }
        JsonNode dirNode = effective.path("modelDirectory");
        if (!dirNode.isTextual() || dirNode.textValue().isBlank()) {
            return ResolvedConfig.errorOf("E5 encoder modelDirectory is not configured");
        }
        Path modelDir;
        try {
            modelDir = Path.of(dirNode.textValue()).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            return ResolvedConfig.errorOf("Invalid E5 modelDirectory: " + e.getMessage());
        }
        if (!Files.isDirectory(modelDir)) {
            return ResolvedConfig.errorOf("E5 modelDirectory does not exist: " + modelDir);
        }
        Path tokenizerPath = modelDir.resolve("tokenizer.json");
        if (!Files.isRegularFile(tokenizerPath)) {
            return ResolvedConfig.errorOf("Missing tokenizer.json in " + modelDir);
        }
        Path modelPath = resolveModelFile(modelDir);
        if (modelPath == null) {
            return ResolvedConfig.errorOf("Missing E5 ONNX model (model_quantized.onnx, onnx/model_quantized.onnx, or e5.onnx) in "
                    + modelDir);
        }
        return ResolvedConfig.ok(new Config(modelPath, tokenizerPath, threads));
    }

    private static Path resolveModelFile(Path modelDir) {
        for (String candidate : MODEL_CANDIDATES) {
            Path resolved = modelDir.resolve(candidate);
            if (Files.isRegularFile(resolved)) {
                return resolved;
            }
        }
        return null;
    }

    private static RuntimeException recordCloseFailure(RuntimeException current, Exception next) {
        RuntimeException wrapped = next instanceof RuntimeException runtime
                ? runtime
                : new IllegalStateException("Failed closing E5Encoder resource: " + next.getMessage(), next);
        if (current == null) {
            return wrapped;
        }
        current.addSuppressed(wrapped);
        return current;
    }

    private record Config(Path modelPath, Path tokenizerPath, int threads) {}

    private record ResolvedConfig(Config config, Optional<String> error) {
        static ResolvedConfig ok(Config config) {
            return new ResolvedConfig(config, Optional.empty());
        }

        static ResolvedConfig errorOf(String message) {
            return new ResolvedConfig(null, Optional.of(message));
        }
    }
}
