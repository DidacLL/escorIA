package escoria.routines.classification;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.PreparedClassify;
import escoria.operations.classification.VectorCentroidFit;
import escoria.operations.encoding.OnnxTextEncode;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.similarity.VectorScoreMatrix;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Classifies text against fitted {@link VectorCentroidFit} class centroids without refitting. */
@Describe(title = "Centroid Classify", advanced = true, value = "Assigns a category to text by comparing its meaning against a saved category model.")
public class CentroidClassifyRoutine extends Routine<PreparedClassify.Input, PreparedClassify.Result>
        implements PreparedClassify, AutoCloseable {

    private static final double TIE_TOLERANCE = 1e-12;

    private final OnnxTextEncode encoder;
    private final boolean createdInternally;

    public CentroidClassifyRoutine(Core core) {
        super(core);
        this.encoder = new OnnxTextEncode(core);
        this.createdInternally = true;
    }

    public CentroidClassifyRoutine(Core core, OnnxTextEncode encoder) {
        super(core);
        this.encoder = Objects.requireNonNull(encoder, "encoder");
        this.createdInternally = false;
    }

    @Override
    protected PreparedClassify.Result execute(PreparedClassify.Input input, Consumer<PreparedClassify.Result> output) {
        Objects.requireNonNull(input, "input");
        var artifact = readModel(core, input.modelName());
        if (input.text() == null || input.text().isBlank()) {
            return new PreparedClassify.Result("", 0.0, true);
        }
        var metadata = artifact.metadata();
        var model = artifact.payload();

        // Stage 1: encode the input text using the same role recorded when the centroids were fitted.
        OnnxTextEncode.Result encoded = core.run(
            encoder, new OnnxTextEncode.Input(List.of(input.text()), model.role())
        ).await();
        if (!metadata.modelId().equals(encoded.modelId())) {
            throw new IllegalArgumentException("Retained centroids use a different encoder.");
        }
        // Stage 2: score against every class centroid via VectorScoreMatrix and apply tie/abstention rules.
        return scoreCentroids(core, model, metadata.dimensions(), encoded.vectors()[0]);
    }

    /** Offline/vector-direct centroid classification; expectedModelId == null skips modelId matching. */
    public static PreparedClassify.Result classifyWithVector(
            Core core, float[] queryVector, String expectedModelId, String modelName) {
        if (queryVector == null) {
            throw new IllegalArgumentException("Query vector is required.");
        }
        var artifact = readModel(core, modelName);
        var metadata = artifact.metadata();
        if (expectedModelId != null && !expectedModelId.equals(metadata.modelId())) {
            throw new IllegalArgumentException("Retained centroids use a different encoder.");
        }
        return scoreCentroids(core, artifact.payload(), metadata.dimensions(), queryVector);
    }

    private static ComputationalStateStore.Artifact<VectorCentroidFit.Model> readModel(Core core, String modelName) {
        try {
            var artifact = ComputationalStateStore.forApplicationRoot(core.getRoot()).read(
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

        var labels = new ArrayList<String>(model.centroids().size());
        var centroidVectors = new float[model.centroids().size()][];
        int idx = 0;
        for (Map.Entry<String, float[]> entry : model.centroids().entrySet()) {
            String label = entry.getKey();
            float[] centroid = entry.getValue();
            if (label == null || label.isBlank() || centroid == null || centroid.length != dimensions) {
                throw new IllegalArgumentException("Invalid centroid entry.");
            }
            labels.add(label);
            centroidVectors[idx++] = centroid;
        }

        VectorScoreMatrix.Result matrix = core.run(
            VectorScoreMatrix.class,
            new VectorScoreMatrix.Input(new float[][] { queryVector }, centroidVectors)
        ).await();
        double[] row = matrix.scores()[0];

        var scores = new TreeMap<String, Double>();
        for (int i = 0; i < labels.size(); i++) {
            double clamped = Math.max(0.0, Math.min(1.0, row[i]));
            scores.put(labels.get(i), clamped);
        }

        String bestLabel = "";
        double bestScore = 0.0;
        for (var entry : scores.entrySet()) {
            if (entry.getValue() > bestScore) {
                bestScore = entry.getValue();
                bestLabel = entry.getKey();
            }
        }
        // Abstain when no centroid has positive similarity or when two labels tie within tolerance.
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

    @Override
    public void close() {
        if (createdInternally) {
            encoder.close();
        }
    }
}
