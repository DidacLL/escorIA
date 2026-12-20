package escoria.operations.ranking;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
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
public class OnnxVectorPrepare extends Operation<OnnxVectorPrepare.Input, OnnxVectorPrepare.PreparedState> {
    public enum Role { QUERY, PASSAGE }
    public record Input(String collectionName, List<String> items, Role role) {}
    public record PreparedState(String name, int itemCount, int dimensions, String modelId) {}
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
        try (var encoder = new OnnxTextEncoder(ModelConfig.load())) {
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
            new ComputationalStateStore().save(KIND, input.collectionName(),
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
