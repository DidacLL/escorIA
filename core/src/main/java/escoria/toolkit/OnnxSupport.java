package escoria.toolkit;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxJavaType;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;

import java.io.IOException;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Lightweight ONNX Runtime + DJL HuggingFace tokenizer helper shared by local neural Operations.
 */
public final class OnnxSupport {

    private OnnxSupport() {}

    public static HuggingFaceTokenizer openTokenizer(Path tokenizerJson) throws IOException {
        ModelConfig.getPath("djl.tokenizer.library").ifPresent(lib -> {
            if (System.getProperty("RUST_LIBRARY_PATH") == null) {
                System.setProperty("RUST_LIBRARY_PATH", lib.toAbsolutePath().toString());
            }
        });
        return HuggingFaceTokenizer.newInstance(tokenizerJson);
    }

    public static OrtSession openSession(Path modelOnnx) throws OrtException {
        try (var options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(Math.max(1, ModelConfig.getInt("onnx.threads", 4)));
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
