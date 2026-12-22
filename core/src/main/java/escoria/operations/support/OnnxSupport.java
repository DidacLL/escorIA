package escoria.operations.support;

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
import java.util.Set;

/**
 * Native session, tokenizer and tensor handling shared by the built-in ONNX Operations.
 *
 * @hidden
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

    /** Opens the files and runtime specified by the Operation's settings. */
    public static LoadedModel open(ModelConfig config, String prefix)
        throws IOException, OrtException {

        Path normModel = config.requirePath(prefix + ".model").toAbsolutePath().normalize();
        Path normTok = config.requirePath(prefix + ".tokenizer").toAbsolutePath().normalize();
        OrtProvider provider = configuredProvider(config);
        if (!OrtEnvironment.getAvailableProviders().contains(provider)) {
            throw new IllegalStateException("ONNX Runtime does not provide " + provider);
        }
        int threads = Math.max(1, config.getInt("onnx.threads", 4));
        int limit = config.getInt(prefix + ".maxTokens", 512);
        if (limit <= 0) {
            throw new IllegalArgumentException(prefix + ".maxTokens must be positive.");
        }

        HuggingFaceTokenizer tokenizer = openTokenizer(normTok, limit, config.getPath("djl.tokenizer.library").orElse(null));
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

    static OrtProvider configuredProvider(ModelConfig config) {
        String configured = config.get("onnx.provider", "CPU").toUpperCase(Locale.ROOT);
        return switch (configured) {
            case "CPU" -> OrtProvider.CPU;
            case "CUDA" -> OrtProvider.CUDA;
            case "DIRECT_ML" -> OrtProvider.DIRECT_ML;
            default -> throw new IllegalArgumentException("Unknown ONNX provider: " + configured);
        };
    }

    private static HuggingFaceTokenizer openTokenizer(Path tokenizerJson, int maxTokens, Path library)
        throws IOException {
        if (library != null && System.getProperty("RUST_LIBRARY_PATH") == null) {
            System.setProperty("RUST_LIBRARY_PATH", library.toAbsolutePath().toString());
        }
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

    /** Runs a tokenized sequence and releases its input tensors. The caller closes the result. */
    public static OrtSession.Result run(LoadedModel model, Encoding input, Set<String> outputs)
        throws OrtException {
        if (!model.session().getOutputNames().containsAll(outputs)) {
            throw new IllegalArgumentException("Expected ONNX outputs " + outputs
                + ", available outputs are " + model.session().getOutputNames());
        }
        var tensors = buildTextInputs(model.session(), input);
        try {
            return model.session().run(tensors, outputs);
        } finally {
            closeAll(tensors);
        }
    }

    /** Builds batch-1 {@code input_ids}, {@code attention_mask}, and (when expected) {@code token_type_ids}. */
    private static Map<String, OnnxTensor> buildTextInputs(OrtSession session, Encoding encoding)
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

    private static void closeAll(Map<String, OnnxTensor> tensors) {
        for (var tensor : tensors.values()) {
            try {
                tensor.close();
            } catch (Exception ignored) {
                // Best-effort tensor cleanup.
            }
        }
    }
}
