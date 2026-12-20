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
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Lightweight ONNX Runtime + DJL HuggingFace tokenizer helper shared by local neural Operations.
 *
 * <p>No global cache is maintained: each {@link LoadedModel} implements {@link AutoCloseable}
 * so the owning Operation instance controls its exact lifetime.
 */
public final class OnnxSupport {

    public record LoadedModel(
        OrtSession session,
        HuggingFaceTokenizer tokenizer,
        OrtProvider provider
    ) implements AutoCloseable {
        @Override
        public void close() {
            try {
                session.close();
            } catch (Exception ignored) {
                // Best-effort cleanup.
            }
            try {
                tokenizer.close();
            } catch (Exception ignored) {
                // Best-effort cleanup.
            }
        }
    }

    private OnnxSupport() {}

    /**
     * Resolves {@code modelKey} and {@code tokenizerKey} from {@link ModelConfig} and opens a new
     * {@link LoadedModel} owned by the caller.
     */
    public static LoadedModel openConfigured(String modelKey, String tokenizerKey, int maxTokens)
        throws IOException, OrtException {

        Path modelPath = ModelConfig.getPath(modelKey).orElseThrow(() ->
            new IllegalStateException("Configure " + modelKey + " in " + ModelConfig.FILE));
        Path tokenizerPath = ModelConfig.getPath(tokenizerKey).orElseThrow(() ->
            new IllegalStateException("Configure " + tokenizerKey + " in " + ModelConfig.FILE));
        return open(modelPath, tokenizerPath, maxTokens);
    }

    /** Opens a new ONNX session and tokenizer owned by the caller (close via {@link LoadedModel#close()}). */
    public static LoadedModel open(Path modelOnnx, Path tokenizerJson, int maxTokens)
        throws IOException, OrtException {

        Path normModel = modelOnnx.toAbsolutePath().normalize();
        Path normTok = tokenizerJson.toAbsolutePath().normalize();
        String configuredProvider = ModelConfig.get("onnx.provider", "CPU").toUpperCase(Locale.ROOT);
        OrtProvider provider = switch (configuredProvider) {
            case "CPU" -> OrtProvider.CPU;
            case "CUDA" -> OrtProvider.CUDA;
            case "DIRECT_ML" -> OrtProvider.DIRECT_ML;
            default -> throw new IllegalArgumentException("Unknown ONNX provider: " + configuredProvider);
        };
        if (!OrtEnvironment.getAvailableProviders().contains(provider)) {
            throw new IllegalStateException("ONNX Runtime does not provide " + configuredProvider);
        }
        int threads = Math.max(1, ModelConfig.getInt("onnx.threads", 4));
        int limit = maxTokens > 0 ? maxTokens : 512;

        HuggingFaceTokenizer tokenizer = openTokenizer(normTok, limit);
        OrtSession session = null;
        try {
            session = openSession(normModel, threads, provider);
            return new LoadedModel(session, tokenizer, provider);
        } catch (OrtException | RuntimeException failure) {
            if (session != null) {
                try { session.close(); } catch (Exception ignored) {}
            }
            tokenizer.close();
            throw failure;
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

    private static OrtSession openSession(Path modelOnnx, int threads, OrtProvider requestedProvider)
        throws OrtException {

        try (var options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(threads);
            if (requestedProvider == OrtProvider.CUDA) {
                options.addCUDA();
            } else if (requestedProvider == OrtProvider.DIRECT_ML) {
                options.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
                options.setMemoryPatternOptimization(false);
                options.addDirectML(0);
            }
            return OrtEnvironment.getEnvironment().createSession(modelOnnx.toString(), options);
        }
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
