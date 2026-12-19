package escoria.toolkit;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxJavaType;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtProvider;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;

import java.io.IOException;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Retained ONNX Runtime + DJL HuggingFace tokenizer helper shared by local neural Operations.
 *
 * <p>Loaded sessions and tokenizers are cached by {@code (modelPath, tokenizerPath, provider,
 * threads, maxTokens)} so repeated Runs avoid paying multi-second cold initialization costs.
 */
public final class OnnxSupport {

    public record LoadedModel(
        OrtSession session,
        HuggingFaceTokenizer tokenizer,
        String provider,
        String modelFingerprint
    ) {}

    private static final ConcurrentHashMap<String, LoadedModel> CACHE = new ConcurrentHashMap<>();

    private OnnxSupport() {}

    /** Returns a cached (or newly loaded) ONNX session and tokenizer for the given paths. */
    public static LoadedModel load(Path modelOnnx, Path tokenizerJson, int maxTokens)
        throws IOException, OrtException {

        Path normModel = modelOnnx.toAbsolutePath().normalize();
        Path normTok = tokenizerJson.toAbsolutePath().normalize();
        String provider = ModelConfig.get("onnx.provider", "CPU").toUpperCase(Locale.ROOT);
        int threads = Math.max(1, ModelConfig.getInt("onnx.threads", 4));
        int limit = maxTokens > 0 ? maxTokens : 512;

        String fingerprint = fingerprint(normModel);
        String key = normModel + "|" + normTok + "|" + provider + "|" + threads + "|" + limit + "|" + fingerprint;

        LoadedModel existing = CACHE.get(key);
        if (existing != null) {
            return existing;
        }
        synchronized (CACHE) {
            existing = CACHE.get(key);
            if (existing != null) {
                return existing;
            }
            HuggingFaceTokenizer tokenizer = openTokenizer(normTok, limit);
            OrtSession session = null;
            try {
                String activeProvider = provider;
                session = openSession(normModel, threads, provider);
                var loaded = new LoadedModel(session, tokenizer, activeProvider, fingerprint);
                CACHE.put(key, loaded);
                return loaded;
            } catch (OrtException | RuntimeException failure) {
                if (session != null) {
                    try { session.close(); } catch (Exception ignored) {}
                }
                tokenizer.close();
                throw failure;
            }
        }
    }

    private static HuggingFaceTokenizer openTokenizer(Path tokenizerJson, int maxTokens) throws IOException {
        ModelConfig.getPath("djl.tokenizer.library").ifPresent(lib -> {
            if (System.getProperty("RUST_LIBRARY_PATH") == null) {
                System.setProperty("RUST_LIBRARY_PATH", lib.toAbsolutePath().toString());
            }
        });
        return HuggingFaceTokenizer.builder()
            .optTokenizerPath(tokenizerJson)
            .optMaxLength(maxTokens)
            .optTruncation(true)
            .optPadding(false)
            .build();
    }

    private static OrtSession openSession(Path modelOnnx, int threads, String requestedProvider)
        throws OrtException {

        var available = OrtEnvironment.getAvailableProviders();
        try (var options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(threads);
            if ("CUDA".equals(requestedProvider) && available.contains(OrtProvider.CUDA)) {
                options.addCUDA();
            } else if ("DIRECT_ML".equals(requestedProvider) && available.contains(OrtProvider.DIRECT_ML)) {
                options.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
                options.setMemoryPatternOptimization(false);
                options.addDirectML(0);
            }
            return OrtEnvironment.getEnvironment().createSession(modelOnnx.toString(), options);
        }
    }

    /** Stable identity string for a model file (name + size + mtime) so caches never mix models. */
    public static String fingerprint(Path file) throws IOException {
        long size = Files.size(file);
        long mtime = Files.getLastModifiedTime(file).toMillis();
        return file.getFileName().toString() + "-" + size + "-" + mtime;
    }

    /** Builds batch-1 {@code input_ids}, {@code attention_mask}, and (when expected) {@code token_type_ids}. */
    public static Map<String, OnnxTensor> buildTextInputs(OrtSession session, Encoding encoding)
        throws OrtException {

        var env = OrtEnvironment.getEnvironment();
        var tensors = new HashMap<String, OnnxTensor>();
        try {
            for (var entry : session.getInputInfo().entrySet()) {
                String name = entry.getKey();
                long[] values = switch (name) {
                    case "input_ids" -> encoding.getIds();
                    case "attention_mask" -> encoding.getAttentionMask();
                    case "token_type_ids" -> encoding.getTypeIds();
                    default -> throw new IllegalArgumentException("Unexpected ONNX input: " + name);
                };
                tensors.put(name, createSequenceTensor(env, entry.getValue(), values));
            }
            return tensors;
        } catch (OrtException | RuntimeException failure) {
            closeAll(tensors);
            throw failure;
        }
    }

    private static OnnxTensor createSequenceTensor(
        OrtEnvironment env, NodeInfo info, long[] values
    ) throws OrtException {
        long[] shape = {1, values.length};
        if (info.getInfo() instanceof TensorInfo tensor && tensor.type == OnnxJavaType.INT32) {
            int[] ints = new int[values.length];
            for (int i = 0; i < values.length; i++) {
                ints[i] = (int) values[i];
            }
            return OnnxTensor.createTensor(env, IntBuffer.wrap(ints), shape);
        }
        return OnnxTensor.createTensor(env, LongBuffer.wrap(values), shape);
    }

    public static void closeAll(Map<String, OnnxTensor> tensors) {
        for (var tensor : tensors.values()) {
            try {
                tensor.close();
            } catch (Exception ignored) {
                // Best-effort tensor cleanup.
            }
        }
    }
}
