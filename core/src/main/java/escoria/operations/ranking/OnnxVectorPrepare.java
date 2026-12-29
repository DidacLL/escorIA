package escoria.operations.ranking;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Describe;
import escoria.protocol.InputHint;
import escoria.core.Operation;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxTextEncoder;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.function.Consumer;

/** Encodes a named collection once for subsequent vector computations. */
@Describe(title = "Prepare Embeddings", advanced = true, value = "Converts a list of texts into meaning vectors once and saves them for reuse across search, clustering, and classification.")
public class OnnxVectorPrepare extends Operation<OnnxVectorPrepare.Input, OnnxVectorPrepare.PreparedState> {
    public enum Role { QUERY, PASSAGE }
    @Describe("Collection name, text items, and encoding role (QUERY or PASSAGE).")
    public record Input(
        @Describe(value = "Unique name for the stored vector collection.", inputHint = InputHint.SHORT_TEXT) String collectionName,
        @Describe("Ordered list of texts to encode.") List<String> items,
        @Describe("Encoding prefix role: QUERY or PASSAGE.") Role role
    ) {}
    @Describe("Summary of the persisted vector collection.")
    public record PreparedState(
        @Describe("Stored collection name.") String name,
        @Describe("Number of encoded items.") int itemCount,
        @Describe("Embedding vector dimensionality.") int dimensions,
        @Describe("SHA-256 identity of the encoder and settings used.") String modelId
    ) {}
    public record Vectors(List<String> items, Role role, float[][] vectors) implements Serializable {}

    public static final String KIND = "vector";
    public static final String FORMAT = "onnx-vector-v1";

    public OnnxVectorPrepare(Core core) { super(core); }

    @Override
    protected PreparedState execute(Input input, Consumer<PreparedState> output) {
        if (input == null || input.items() == null || input.items().isEmpty() || input.role() == null) {
            throw new IllegalArgumentException("A nonempty collection and encoding role are required.");
        }
        if (input.items().stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("Null text item.");
        }
        List<String> items = List.copyOf(input.items());
        // Encode all items once under the requested role and persist vectors with modelId/dimensions metadata.
        try (var encoder = new OnnxTextEncoder(ModelConfig.loadFromRoot(core.getRoot()))) {
            float[][] vectors = new float[items.size()][];
            int dimensions = 0;
            for (int i = 0; i < items.size(); i++) {
                vectors[i] = encoder.encode(items.get(i), input.role() == Role.QUERY);
                if (i == 0) dimensions = vectors[i].length;
                else if (vectors[i].length != dimensions) {
                    throw new IllegalArgumentException("Inconsistent embedding dimensions.");
                }
            }
            String modelId = encoder.modelId();
            ComputationalStateStore.forApplicationRoot(core.getRoot()).save(KIND, input.collectionName(),
                    new ComputationalStateStore.Metadata(FORMAT, modelId, dimensions),
                    new Vectors(items, input.role(), vectors));
            return new PreparedState(input.collectionName(), items.size(), dimensions, modelId);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX embedding inference failed.", failure);
        }
    }
}
