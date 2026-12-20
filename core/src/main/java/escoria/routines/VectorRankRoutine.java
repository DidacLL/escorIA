package escoria.routines;

import escoria.core.Core;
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

    @Override
    protected Rank.Result execute(Rank.Input input, Consumer<Rank.Result> output) {
        Objects.requireNonNull(input, "input");
        var candidates = input.candidates();
        if (candidates.isEmpty()) {
            return new Rank.Result(List.of());
        }

        OnnxTextEncode.Result queryEncoded = core.run(
            encoder, new OnnxTextEncode.Input(List.of(input.query()), OnnxVectorPrepare.Role.QUERY)
        ).await();
        OnnxTextEncode.Result passagesEncoded = core.run(
            encoder, new OnnxTextEncode.Input(candidates, OnnxVectorPrepare.Role.PASSAGE)
        ).await();
        VectorScoreMatrix.Result matrix = core.run(
            VectorScoreMatrix.class,
            new VectorScoreMatrix.Input(queryEncoded.vectors(), passagesEncoded.vectors())
        ).await();

        return RankedPassages.order(candidates, matrix.scores()[0], input.topK());
    }

    @Override
    public void close() {
        if (createdInternally) {
            encoder.close();
        }
    }
}
