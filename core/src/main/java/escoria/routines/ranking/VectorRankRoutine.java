package escoria.routines.ranking;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.Rank;
import escoria.operations.encoding.OnnxTextEncode;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.ranking.RankedPassages;
import escoria.operations.similarity.VectorScoreMatrix;
import escoria.operations.support.OnnxTextEncoder;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Cold dense retrieval Routine: encodes query and candidates via {@link OnnxTextEncode} and scores via {@link VectorScoreMatrix}. */
@Describe(title = "Embedding Rank", advanced = true, value = "Ranks a list of texts by how closely their meaning matches the search query.")
public class VectorRankRoutine extends Routine<Rank.Input, Rank.Result>
        implements Rank, AutoCloseable {

    private final OnnxTextEncode encoder;
    private final boolean createdInternally;

    public VectorRankRoutine(Core core) {
        super(core);
        this.encoder = new OnnxTextEncode(core);
        this.createdInternally = true;
    }

    public VectorRankRoutine(Core core, OnnxTextEncode encoder) {
        super(core);
        this.encoder = Objects.requireNonNull(encoder, "encoder");
        this.createdInternally = false;
    }

    public static boolean isConfigured() {
        return OnnxTextEncoder.isConfigured();
    }

    public static boolean isConfigured(java.nio.file.Path root) {
        return OnnxTextEncoder.isConfigured(root);
    }

    @Override
    protected Rank.Result execute(Rank.Input input, Consumer<Rank.Result> output) {
        Objects.requireNonNull(input, "input");
        var candidates = input.candidates();
        if (candidates.isEmpty()) {
            return new Rank.Result(List.of());
        }

        // Stage 1: encode the query and all candidate passages through Core using the encoder
        // instance (lazy-opened once and kept warm across both calls).
        OnnxTextEncode.Result queryEncoded = core.run(
            encoder, new OnnxTextEncode.Input(List.of(input.query()), OnnxVectorPrepare.Role.QUERY)
        ).await();
        OnnxTextEncode.Result passagesEncoded = core.run(
            encoder, new OnnxTextEncode.Input(candidates, OnnxVectorPrepare.Role.PASSAGE)
        ).await();
        // Stage 2: compute the 1xN cosine score row via VectorScoreMatrix, then sort descending.
        VectorScoreMatrix.Result matrix = core.run(
            VectorScoreMatrix.class,
            new VectorScoreMatrix.Input(queryEncoded.vectors(), passagesEncoded.vectors())
        ).await();

        return RankedPassages.order(candidates, matrix.scores()[0], input.topK());
    }

    @Override
    public void close() {
        // Only dispose the encoder if this Routine created it; caller-owned shared encoders stay open.
        if (createdInternally) {
            encoder.close();
        }
    }
}
