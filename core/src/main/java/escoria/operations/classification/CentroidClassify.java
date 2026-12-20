package escoria.operations.classification;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.PreparedClassify;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.similarity.VectorSimilarity;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxTextEncoder;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Classifies text against fitted VectorCentroidFit class centroids without refitting. */
public class CentroidClassify extends Operation<PreparedClassify.Input, PreparedClassify.Result>
        implements PreparedClassify {

    private static final double TIE_TOLERANCE = 1e-12;

    public CentroidClassify(Core core) {
        super(core);
    }

    @Override
    public PreparedClassify.Result execute(PreparedClassify.Input input, Consumer<PreparedClassify.Result> output) {
        Objects.requireNonNull(input, "input");
        var artifact = readModel(input.modelName());
        if (input.text() == null || input.text().isBlank()) {
            return new PreparedClassify.Result("", 0.0, true);
        }
        var metadata = artifact.metadata();
        var model = artifact.payload();

        float[] queryVector;
        try (var encoder = new OnnxTextEncoder(ModelConfig.load())) {
            if (!metadata.modelId().equals(encoder.modelId())) {
                throw new IllegalArgumentException("Retained centroids use a different encoder.");
            }
            queryVector = encoder.encode(input.text(), model.role() == OnnxVectorPrepare.Role.QUERY);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX query encoding failed.", failure);
        }

        return scoreCentroids(core, model, metadata.dimensions(), queryVector);
    }

    /** Offline/vector-direct centroid classification; expectedModelId == null skips modelId matching. */
    public static PreparedClassify.Result classifyWithVector(
            Core core, float[] queryVector, String expectedModelId, String modelName) {
        if (queryVector == null) {
            throw new IllegalArgumentException("Query vector is required.");
        }
        var artifact = readModel(modelName);
        var metadata = artifact.metadata();
        if (expectedModelId != null && !expectedModelId.equals(metadata.modelId())) {
            throw new IllegalArgumentException("Retained centroids use a different encoder.");
        }
        return scoreCentroids(core, artifact.payload(), metadata.dimensions(), queryVector);
    }

    private static ComputationalStateStore.Artifact<VectorCentroidFit.Model> readModel(String modelName) {
        try {
            var artifact = new ComputationalStateStore().read(
                    VectorCentroidFit.KIND, modelName, VectorCentroidFit.Model.class);
            var metadata = artifact.metadata();
            var model = artifact.payload();
            if (!VectorCentroidFit.FORMAT.equals(metadata.format())
                    || metadata.modelId() == null
                    || metadata.dimensions() == null
                    || metadata.dimensions() <= 0
                    || model.role() == null
                    || model.centroids() == null
                    || model.centroids().isEmpty()) {
                throw new IllegalArgumentException("Incompatible retained centroid model.");
            }
            return artifact;
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot load centroid model " + modelName, failure);
        }
    }

    private static PreparedClassify.Result scoreCentroids(
            Core core, VectorCentroidFit.Model model, int dimensions, float[] queryVector) {
        if (queryVector.length != dimensions) {
            throw new IllegalArgumentException("Incompatible query vector dimensions.");
        }

        var similarity = new VectorSimilarity(core);
        var scores = new TreeMap<String, Double>();
        for (Map.Entry<String, float[]> entry : model.centroids().entrySet()) {
            String label = entry.getKey();
            float[] centroid = entry.getValue();
            if (label == null || label.isBlank() || centroid == null || centroid.length != dimensions) {
                throw new IllegalArgumentException("Invalid centroid entry.");
            }
            double cosine = similarity.execute(
                    new VectorSimilarity.Input(queryVector, centroid), ignored -> {}).score();
            double clamped = Math.max(0.0, Math.min(1.0, cosine));
            scores.put(label, clamped);
        }

        String bestLabel = "";
        double bestScore = 0.0;
        for (var entry : scores.entrySet()) {
            if (entry.getValue() > bestScore) {
                bestScore = entry.getValue();
                bestLabel = entry.getKey();
            }
        }
        if (bestScore <= 0.0) {
            return new PreparedClassify.Result("", 0.0, true);
        }

        int tiedCount = 0;
        for (double score : scores.values()) {
            if (bestScore - score <= TIE_TOLERANCE) {
                tiedCount++;
                if (tiedCount > 1) {
                    return new PreparedClassify.Result("", 0.0, true);
                }
            }
        }
        return new PreparedClassify.Result(bestLabel, bestScore, false);
    }
}
