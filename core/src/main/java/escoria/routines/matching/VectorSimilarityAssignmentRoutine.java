package escoria.routines.matching;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.PairAssignment;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.similarity.VectorScoreMatrix;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Loads two retained {@link OnnxVectorPrepare} collections, computes cosine similarity weights
 * via {@link VectorScoreMatrix} without re-encoding, filters by {@code minWeight}, and invokes
 * {@link PairAssignment#best()}.
 */
@Describe(title = "Embedding Assignment", advanced = true, value = "Compares two saved collections by meaning and finds the best one-to-one pairing.")
public class VectorSimilarityAssignmentRoutine
        extends Routine<VectorSimilarityAssignmentRoutine.Input, PairAssignment.Result> {

    @Describe("Two prepared vector collection names and minimum cosine weight for one-to-one assignment.")
    public record Input(
        @Describe("Name of the left prepared vector collection.") String leftCollectionName,
        @Describe("Name of the right prepared vector collection.") String rightCollectionName,
        @Describe("Minimum positive cosine similarity required to consider a pair.") double minWeight
    ) {}

    public VectorSimilarityAssignmentRoutine(Core core) {
        super(core);
    }

    @Override
    protected PairAssignment.Result execute(Input input, Consumer<PairAssignment.Result> output) {
        if (input == null) {
            throw new IllegalArgumentException("Input is required.");
        }
        if (!Double.isFinite(input.minWeight()) || input.minWeight() <= 0.0) {
            throw new IllegalArgumentException("minWeight must be finite and positive.");
        }
        Objects.requireNonNull(input.leftCollectionName(), "leftCollectionName");
        Objects.requireNonNull(input.rightCollectionName(), "rightCollectionName");

        var store = ComputationalStateStore.forApplicationRoot(core.getRoot());
        ComputationalStateStore.Artifact<OnnxVectorPrepare.Vectors> leftArtifact;
        ComputationalStateStore.Artifact<OnnxVectorPrepare.Vectors> rightArtifact;
        try {
            leftArtifact = store.read(OnnxVectorPrepare.KIND, input.leftCollectionName(), OnnxVectorPrepare.Vectors.class);
            rightArtifact = store.read(OnnxVectorPrepare.KIND, input.rightCollectionName(), OnnxVectorPrepare.Vectors.class);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }

        validateArtifact(leftArtifact, input.leftCollectionName());
        validateArtifact(rightArtifact, input.rightCollectionName());

        var leftMeta = leftArtifact.metadata();
        var rightMeta = rightArtifact.metadata();
        if (!leftMeta.modelId().equals(rightMeta.modelId()) || !leftMeta.dimensions().equals(rightMeta.dimensions())) {
            throw new IllegalArgumentException("Vector collections must share the same modelId and dimensions.");
        }

        var leftState = leftArtifact.payload();
        var rightState = rightArtifact.payload();

        // Stage 1: compute the MxN cosine matrix over retained vectors without re-encoding.
        VectorScoreMatrix.Result matrix = core.run(
            VectorScoreMatrix.class,
            new VectorScoreMatrix.Input(leftState.vectors(), rightState.vectors())
        ).await();
        double[][] scores = matrix.scores();

        // Stage 2: filter pairs by minWeight and solve the optimal bipartite assignment.
        var weights = new ArrayList<PairAssignment.PairWeight>();
        for (int i = 0; i < leftState.items().size(); i++) {
            String leftItem = leftState.items().get(i);
            for (int j = 0; j < rightState.items().size(); j++) {
                double score = scores[i][j];
                if (score >= input.minWeight()) {
                    weights.add(new PairAssignment.PairWeight(leftItem, rightState.items().get(j), score));
                }
            }
        }
        return core.run(
            PairAssignment.best(),
            new PairAssignment.Input(leftState.items(), rightState.items(), weights)
        ).await();
    }

    private static void validateArtifact(
        ComputationalStateStore.Artifact<OnnxVectorPrepare.Vectors> artifact,
        String collectionName
    ) {
        var metadata = artifact.metadata();
        var state = artifact.payload();
        if (!OnnxVectorPrepare.FORMAT.equals(metadata.format())
                || metadata.modelId() == null || metadata.modelId().isBlank()
                || metadata.dimensions() == null || metadata.dimensions() <= 0
                || state.items() == null || state.vectors() == null
                || state.items().size() != state.vectors().length
                || state.items().stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Incompatible retained vector collection: " + collectionName);
        }
    }
}
