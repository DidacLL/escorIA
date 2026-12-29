package escoria.routines.similarity;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.TextSimilarity;
import escoria.operations.encoding.OnnxTextEncode;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.similarity.VectorSimilarity;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Symmetric semantic comparison using {@link OnnxTextEncode} and {@link VectorSimilarity}. */
@Describe(title = "Embedding Similarity", category = "Organize & Compare", value = "Scores how similar two texts are in meaning using the local embedding model.")
public class EmbeddingTextSimilarityRoutine extends Routine<TextSimilarity.Input, TextSimilarity.Result>
        implements TextSimilarity, AutoCloseable {

    private final OnnxTextEncode encoder;
    private final boolean createdInternally;

    public EmbeddingTextSimilarityRoutine(Core core) {
        super(core);
        this.encoder = new OnnxTextEncode(core);
        this.createdInternally = true;
    }

    public EmbeddingTextSimilarityRoutine(Core core, OnnxTextEncode encoder) {
        super(core);
        this.encoder = Objects.requireNonNull(encoder, "encoder");
        this.createdInternally = false;
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input must not be null");
        String left = input.left() == null ? "" : input.left();
        String right = input.right() == null ? "" : input.right();
        if (left.equals(right)) return new Result(1.0);
        if (left.isBlank() || right.isBlank()) {
            return new Result(left.isBlank() && right.isBlank() ? 1.0 : 0.0);
        }

        // Both texts share the same role: neither is a retrieval query.
        OnnxTextEncode.Result encoded = core.run(
            encoder, new OnnxTextEncode.Input(List.of(left, right), OnnxVectorPrepare.Role.PASSAGE)
        ).await();
        VectorSimilarity.Result similarity = core.run(
            VectorSimilarity.class,
            new VectorSimilarity.Input(encoded.vectors()[0], encoded.vectors()[1])
        ).await();
        // Negative cosine represents opposition, not positive similarity.
        return new Result(Math.max(0.0, similarity.score()));
    }

    @Override
    public void close() {
        if (createdInternally) {
            encoder.close();
        }
    }
}
