package escoria.operations.encoding;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxTextEncoder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;

/**
 * Atomic ONNX text embedding Operation that encodes a batch of texts into normalized dense vectors.
 *
 * <p>Lazily opens its {@link OnnxTextEncoder} on first execution and keeps it alive until
 * {@link #close()} is invoked. Uses a read/write lock so concurrent Runs can execute inference in
 * parallel while {@link #close()} waits for in-flight calls before releasing native resources.
 */
@Describe(title = "Text Embeddings", advanced = true, value = "Turns a list of texts into numeric meaning vectors using the local embedding model.")
public class OnnxTextEncode extends Operation<OnnxTextEncode.Input, OnnxTextEncode.Result>
        implements AutoCloseable {

    @Describe("Batch of texts and encoding role (QUERY or PASSAGE) for ONNX embedding.")
    public record Input(
        @Describe("Nonempty list of texts to encode.") List<String> texts,
        @Describe("Encoding prefix role: QUERY or PASSAGE.") OnnxVectorPrepare.Role role
    ) {}
    @Describe("Normalized dense embedding vectors, dimensionality, and encoder model identity.")
    public record Result(
        @Describe("Normalized float vectors matching the input text order.") float[][] vectors,
        @Describe("Number of dimensions per vector.") int dimensions,
        @Describe("SHA-256 identity of the encoder and settings used.") String modelId
    ) {}

    private final ReentrantReadWriteLock lifecycleLock = new ReentrantReadWriteLock();
    private volatile OnnxTextEncoder encoder;
    private boolean closed;

    public OnnxTextEncode(Core core) {
        super(core);
    }

    public static boolean isAvailable() {
        return OnnxTextEncoder.isConfigured();
    }

    public static boolean isAvailable(java.nio.file.Path root) {
        return OnnxTextEncoder.isConfigured(root);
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

        // Hold the read lock across inference so close() cannot tear down native OrtSession mid-call.
        var readLock = lifecycleLock.readLock();
        readLock.lock();
        try {
            OnnxTextEncoder active = ensureEncoderLocked();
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
        } finally {
            readLock.unlock();
        }
    }

    /** Thread-safe lazy open called while holding {@code lifecycleLock.readLock()}. */
    private OnnxTextEncoder ensureEncoderLocked() {
        if (closed) {
            throw new IllegalStateException("OnnxTextEncode has already been closed.");
        }
        OnnxTextEncoder current = encoder;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (closed) {
                throw new IllegalStateException("OnnxTextEncode has already been closed.");
            }
            if (encoder == null) {
                try {
                    encoder = new OnnxTextEncoder(ModelConfig.loadFromRoot(core.getRoot()));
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
    public void close() {
        var writeLock = lifecycleLock.writeLock();
        writeLock.lock();
        try {
            closed = true;
            if (encoder != null) {
                encoder.close();
                encoder = null;
            }
        } finally {
            writeLock.unlock();
        }
    }
}
