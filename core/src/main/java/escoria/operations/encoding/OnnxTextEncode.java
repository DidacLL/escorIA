package escoria.operations.encoding;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxTextEncoder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Atomic ONNX text embedding Operation that encodes a batch of texts into normalized dense vectors.
 *
 * <p>Lazily opens its {@link OnnxTextEncoder} on first execution and keeps it alive until
 * {@link #close()} is invoked. One-shot {@code core.run(OnnxTextEncode.class, input)} runs close
 * the encoder automatically on finish; Routines that retain an instance via
 * {@code core.run(encoder, input)} keep the model warm across multiple calls.
 */
public class OnnxTextEncode extends Operation<OnnxTextEncode.Input, OnnxTextEncode.Result>
        implements AutoCloseable {

    public record Input(List<String> texts, OnnxVectorPrepare.Role role) {}
    public record Result(float[][] vectors, int dimensions, String modelId) {}

    private volatile OnnxTextEncoder encoder;
    private volatile boolean closed;

    public OnnxTextEncode(Core core) {
        super(core);
    }

    public static boolean isAvailable() {
        return OnnxTextEncoder.isConfigured();
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.texts() == null || input.texts().isEmpty() || input.role() == null) {
            throw new IllegalArgumentException("Nonempty texts and encoding role are required.");
        }
        for (int i = 0; i < input.texts().size(); i++) {
            if (input.texts().get(i) == null) {
                throw new IllegalArgumentException("Null text at index " + i);
            }
        }
        // Open the ONNX session only on first execution; if a Routine never reaches this stage,
        // no model is loaded into memory.
        OnnxTextEncoder active = ensureEncoder();
        boolean query = input.role() == OnnxVectorPrepare.Role.QUERY;
        float[][] vectors = new float[input.texts().size()][];
        int dimensions = 0;
        try {
            // Encode each text with its configured role prefix (query vs. passage) and verify
            // consistent output dimensionality across the batch.
            for (int i = 0; i < input.texts().size(); i++) {
                vectors[i] = active.encode(input.texts().get(i), query);
                if (i == 0) {
                    dimensions = vectors[i].length;
                } else if (vectors[i].length != dimensions) {
                    throw new IllegalArgumentException("Inconsistent embedding dimensions.");
                }
            }
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX embedding inference failed.", failure);
        }
        return new Result(vectors, dimensions, active.modelId());
    }

    /** Thread-safe double-checked lazy open so concurrent Runs can share one warm encoder. */
    private OnnxTextEncoder ensureEncoder() {
        OnnxTextEncoder current = encoder;
        if (current != null && !closed) {
            return current;
        }
        synchronized (this) {
            if (closed) {
                throw new IllegalStateException("OnnxTextEncode has already been closed.");
            }
            if (encoder == null) {
                try {
                    encoder = new OnnxTextEncoder(ModelConfig.load());
                } catch (IOException failure) {
                    throw new UncheckedIOException("Cannot open ONNX text encoder.", failure);
                } catch (OrtException failure) {
                    throw new IllegalStateException("Cannot initialize ONNX text encoder.", failure);
                }
            }
            return encoder;
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        if (encoder != null) {
            encoder.close();
            encoder = null;
        }
    }
}
