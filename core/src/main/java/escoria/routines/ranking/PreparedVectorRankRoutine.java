package escoria.routines.ranking;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.PreparedRank;
import escoria.operations.encoding.OnnxTextEncode;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.ranking.RankedPassages;
import escoria.operations.similarity.VectorScoreMatrix;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Dense retrieval Routine against retained passage embeddings; encodes only the query via {@link OnnxTextEncode}. */
@Describe(title = "Prepared Embedding Rank", advanced = true, value = "Searches a previously prepared collection by meaning without re-encoding its items.")
public class PreparedVectorRankRoutine extends Routine<PreparedRank.Input, PreparedRank.Result>
        implements PreparedRank, AutoCloseable {

    private final OnnxTextEncode encoder;
    private final boolean createdInternally;

    public PreparedVectorRankRoutine(Core core) {
        super(core);
        this.encoder = new OnnxTextEncode(core);
        this.createdInternally = true;
    }

    public PreparedVectorRankRoutine(Core core, OnnxTextEncode encoder) {
        super(core);
        this.encoder = Objects.requireNonNull(encoder, "encoder");
        this.createdInternally = false;
    }

    @Override
    protected PreparedRank.Result execute(PreparedRank.Input input, Consumer<PreparedRank.Result> output) {
        Objects.requireNonNull(input, "input");
        try {
            // Stage 1: load retained passage vectors and verify model/role metadata.
            var artifact = readValidatedPassageArtifact(core, input.collectionName());
            var metadata = artifact.metadata();
            var state = artifact.payload();

            // Stage 2: encode only the query through Core and ensure the active model matches
            // the encoder that produced the retained passage vectors.
            OnnxTextEncode.Result encoded = core.run(
                encoder, new OnnxTextEncode.Input(List.of(input.query()), OnnxVectorPrepare.Role.QUERY)
            ).await();
            if (!metadata.modelId().equals(encoded.modelId())) {
                throw new IllegalArgumentException("Retained vectors use a different encoder.");
            }
            // Stage 3: score query against stored passage vectors via VectorScoreMatrix.
            return scoreWithVector(core, metadata, state, encoded.vectors()[0], input.topK());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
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
            var artifact = readValidatedPassageArtifact(core, collectionName);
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
        Core core, String collectionName
    ) throws IOException {
        var artifact = ComputationalStateStore.forApplicationRoot(core.getRoot()).read(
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
        if (state.items().isEmpty()) {
            return new PreparedRank.Result(List.of());
        }
        VectorScoreMatrix.Result matrix = core.run(
            VectorScoreMatrix.class,
            new VectorScoreMatrix.Input(new float[][] { query }, state.vectors())
        ).await();
        return new PreparedRank.Result(RankedPassages.order(state.items(), matrix.scores()[0], topK).matches());
    }

    @Override
    public void close() {
        // Close only internally created encoders; caller-provided shared encoders stay alive.
        if (createdInternally) {
            encoder.close();
        }
    }
}
