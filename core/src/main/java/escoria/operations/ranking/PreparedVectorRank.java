package escoria.operations.ranking;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.PreparedRank;
import escoria.operations.similarity.VectorSimilarity;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxTextEncoder;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.function.Consumer;

/** Dense retrieval against retained passage embeddings; only the query is encoded. */
public class PreparedVectorRank extends Operation<PreparedRank.Input, PreparedRank.Result>
        implements PreparedRank {
    public PreparedVectorRank(Core core) {
        super(core);
    }

    @Override
    public PreparedRank.Result execute(PreparedRank.Input input, Consumer<PreparedRank.Result> output) {
        Objects.requireNonNull(input, "input");
        try {
            var artifact = readValidatedPassageArtifact(input.collectionName());
            var metadata = artifact.metadata();
            var state = artifact.payload();
            float[] query;
            try (var encoder = new OnnxTextEncoder(ModelConfig.load())) {
                if (!metadata.modelId().equals(encoder.modelId())) {
                    throw new IllegalArgumentException("Retained vectors use a different encoder.");
                }
                query = encoder.encode(input.query(), true);
            }
            return scoreWithVector(core, metadata, state, query, input.topK());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX query encoding failed.", failure);
        }
    }

    /**
     * Ranks retained passage vectors using a precomputed query vector without invoking the ONNX encoder.
     * Passing {@code null} for {@code expectedModelId} skips the model identity check while still
     * validating positive dimensions and {@link OnnxVectorPrepare.Role#PASSAGE}.
     */
    public static PreparedRank.Result rankWithVector(
        Core core,
        float[] queryVector,
        String expectedModelId,
        String collectionName,
        int topK
    ) {
        Objects.requireNonNull(queryVector, "queryVector");
        Objects.requireNonNull(collectionName, "collectionName");
        if (queryVector.length == 0) {
            throw new IllegalArgumentException("Query vector must have positive dimensions.");
        }
        try {
            var artifact = readValidatedPassageArtifact(collectionName);
            var metadata = artifact.metadata();
            var state = artifact.payload();
            if (expectedModelId != null && !metadata.modelId().equals(expectedModelId)) {
                throw new IllegalArgumentException("Retained vectors use a different encoder.");
            }
            return scoreWithVector(core, metadata, state, queryVector, topK);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static ComputationalStateStore.Artifact<OnnxVectorPrepare.Vectors> readValidatedPassageArtifact(
        String collectionName
    ) throws IOException {
        var artifact = new ComputationalStateStore().read(
            OnnxVectorPrepare.KIND, collectionName, OnnxVectorPrepare.Vectors.class);
        var metadata = artifact.metadata();
        var state = artifact.payload();
        if (!OnnxVectorPrepare.FORMAT.equals(metadata.format())
                || metadata.modelId() == null || metadata.modelId().isBlank()
                || metadata.dimensions() == null || metadata.dimensions() <= 0
                || state.role() != OnnxVectorPrepare.Role.PASSAGE
                || state.items() == null || state.vectors() == null
                || state.items().size() != state.vectors().length
                || state.items().stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Incompatible retained passage vectors.");
        }
        return artifact;
    }

    private static PreparedRank.Result scoreWithVector(
        Core core,
        ComputationalStateStore.Metadata metadata,
        OnnxVectorPrepare.Vectors state,
        float[] query,
        int topK
    ) {
        if (query.length != metadata.dimensions()) {
            throw new IllegalArgumentException("Incompatible query dimensions.");
        }
        var similarity = new VectorSimilarity(core);
        var scores = new double[state.items().size()];
        for (int i = 0; i < scores.length; i++) {
            scores[i] = similarity.execute(
                new VectorSimilarity.Input(query, state.vectors()[i]), ignored -> {}).score();
        }
        return new PreparedRank.Result(RankedPassages.order(state.items(), scores, topK).matches());
    }
}
