package escoria.routines.ranking;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.Rank;
import escoria.operations.encoding.OnnxTextEncode;
import escoria.operations.ranking.LexicalRank;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Lexical candidate selection followed by dense reranking via {@link VectorRankRoutine}. */
@Describe(title = "Hybrid Rank", category = "Search, Extract & Verify", value = "Finds likely matches with fast keyword search, then re-orders the top results by meaning.")
public class HybridRankRoutine extends Routine<Rank.Input, Rank.Result>
        implements Rank, AutoCloseable {

    private final OnnxTextEncode encoder;
    private final boolean createdInternally;

    public HybridRankRoutine(Core core) {
        super(core);
        this.encoder = new OnnxTextEncode(core);
        this.createdInternally = true;
    }

    public HybridRankRoutine(Core core, OnnxTextEncode encoder) {
        super(core);
        this.encoder = Objects.requireNonNull(encoder, "encoder");
        this.createdInternally = false;
    }

    @Override
    protected Rank.Result execute(Rank.Input input, Consumer<Rank.Result> output) {
        Objects.requireNonNull(input, "input");
        int size = input.candidates().size();
        if (size == 0) return new Rank.Result(List.of());
        int limit = input.topK() <= 0 ? size : Math.min(size, input.topK());
        // Stage 1: oversample with cheap lexical BM25; an all-results request retains every candidate.
        int shortlistSize = (int) Math.min(size, Math.max(32L, 4L * limit));
        Rank.Result lexical = core.run(LexicalRank.class,
            new Rank.Input(input.query(), input.candidates(), shortlistSize)).await();
        // Restore original order before reranking so equal vector scores retain input order.
        var shortlist = lexical.matches().stream()
            .sorted(Comparator.comparingInt(Rank.Match::index)).toList();
        // Stage 2: dense rerank using the shared warm encoder without closing it prematurely.
        var denseRanker = new VectorRankRoutine(core, encoder);
        Rank.Result dense = core.run(denseRanker,
            new Rank.Input(input.query(), shortlist.stream().map(Rank.Match::text).toList(), limit)).await();
        return new Rank.Result(dense.matches().stream().map(match ->
            new Rank.Match(shortlist.get(match.index()).index(), match.text(), match.score())).toList());
    }

    @Override
    public void close() {
        if (createdInternally) {
            encoder.close();
        }
    }
}
