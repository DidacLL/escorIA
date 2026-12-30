package escoria.operations.classification;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.protocol.InputHint;
import escoria.core.Operation;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Fits normalized class centroids from previously prepared vectors. */
@Describe(title = "Fit Vector Centroids", advanced = true, value = "Learns the typical meaning of each category from a saved embedding collection and saves the model.")
public class VectorCentroidFit extends Operation<VectorCentroidFit.Input, VectorCentroidFit.FittedModel> {
    @Describe("Target model name, source vector collection, and one class label per vector.")
    public record Input(
        @Describe(value = "Unique name for the stored centroid model.", inputHint = InputHint.SHORT_TEXT) String modelName,
        @Describe("Name of the prepared vector collection to aggregate.") String vectorCollectionName,
        @Describe("Class labels aligned 1-to-1 with the vectors in the collection.") List<String> labels
    ) {}
    public record FittedModel(String name, int exampleCount, List<String> labels) {}
    public record Model(int exampleCount, OnnxVectorPrepare.Role role, Map<String, float[]> centroids) implements Serializable {}

    public static final String KIND = "vector-centroid";
    public static final String FORMAT = "vector-centroid-v1";

    public VectorCentroidFit(Core core) { super(core); }

    @Override
    protected FittedModel execute(Input input, Consumer<FittedModel> output) {
        if (input == null || input.labels() == null) {
            throw new IllegalArgumentException("A vector collection and corresponding labels are required.");
        }
        var store = ComputationalStateStore.forApplicationRoot(core.getRoot());
        try {
            var source = store.read(OnnxVectorPrepare.KIND, input.vectorCollectionName(),
                    OnnxVectorPrepare.Vectors.class);
            var metadata = source.metadata();
            var payload = source.payload();
            if (!OnnxVectorPrepare.FORMAT.equals(metadata.format()) || metadata.modelId() == null
                    || payload == null || metadata.dimensions() == null || metadata.dimensions() <= 0) {
                throw new IllegalArgumentException("Incompatible vector collection.");
            }
            int dimensions = metadata.dimensions();
            float[][] vectors = payload.vectors();
            List<String> labels = new ArrayList<>(input.labels());
            if (vectors == null || vectors.length == 0 || payload.items() == null
                    || payload.items().size() != vectors.length || payload.role() == null
                    || labels.size() != vectors.length) {
                throw new IllegalArgumentException("Expected one label per prepared vector.");
            }

            // Sum vectors per class label, then L2-normalize each class sum to produce unit centroids.
            var sums = new TreeMap<String, double[]>();
            for (int i = 0; i < vectors.length; i++) {
                String label = labels.get(i);
                float[] vector = vectors[i];
                if (label == null || label.isBlank() || vector == null || vector.length != dimensions) {
                    throw new IllegalArgumentException("Invalid label or vector at item " + i);
                }
                var sum = sums.computeIfAbsent(label, key -> new double[dimensions]);
                double squaredNorm = 0.0;
                for (int d = 0; d < dimensions; d++) {
                    if (!Float.isFinite(vector[d])) {
                        throw new IllegalArgumentException("Nonfinite vector at item " + i);
                    }
                    squaredNorm += (double) vector[d] * vector[d];
                    sum[d] += vector[d];
                }
                if (Math.abs(squaredNorm - 1.0) > 1e-5) {
                    throw new IllegalArgumentException("Expected normalized vector at item " + i);
                }
            }

            var centroids = new TreeMap<String, float[]>();
            for (var entry : sums.entrySet()) {
                double[] sum = entry.getValue();
                double scale = 0.0;
                for (double component : sum) scale = Math.max(scale, Math.abs(component));
                if (scale == 0.0) {
                    throw new IllegalArgumentException("Undefined centroid direction for label " + entry.getKey());
                }
                double normSq = 0.0;
                for (double component : sum) {
                    double v = component / scale;
                    normSq += v * v;
                }
                double invNorm = 1.0 / (scale * Math.sqrt(normSq));
                // Normalizing the sum is equivalent to normalizing the arithmetic mean.
                float[] centroid = new float[dimensions];
                for (int d = 0; d < dimensions; d++) centroid[d] = (float) (sum[d] * invNorm);
                centroids.put(entry.getKey(), centroid);
            }
            store.save(KIND, input.modelName(),
                    new ComputationalStateStore.Metadata(FORMAT, metadata.modelId(), dimensions),
                    new Model(vectors.length, payload.role(), centroids));
            return new FittedModel(input.modelName(), vectors.length, new ArrayList<>(centroids.keySet()));
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot fit vector centroids " + input.modelName(), failure);
        }
    }
}
