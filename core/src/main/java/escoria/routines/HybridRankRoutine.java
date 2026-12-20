package escoria.routines;

import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.Rank;
import escoria.operations.ranking.LexicalRank;
import escoria.operations.ranking.VectorRank;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Lexical candidate selection followed by dense reranking. */
public class HybridRankRoutine extends Routine<Rank.Input, Rank.Result> implements Rank {
    public HybridRankRoutine(Core core) {
        super(core);
    }

    @Override
    public Rank.Result execute(Rank.Input input, Consumer<Rank.Result> output) {
        Objects.requireNonNull(input, "input");
        int size = input.candidates().size();
        if (size == 0) return new Rank.Result(List.of());
        int limit = input.topK() <= 0 ? size : Math.min(size, input.topK());
        // Oversample the requested results; an all-results request must retain every candidate.
        int shortlistSize = (int) Math.min(size, Math.max(32L, 4L * limit));
        Rank.Result lexical = core.run(LexicalRank.class,
            new Rank.Input(input.query(), input.candidates(), shortlistSize)).await();
        // Restore original order before reranking so equal vector scores retain input order.
        var shortlist = lexical.matches().stream()
            .sorted(Comparator.comparingInt(Rank.Match::index)).toList();
        Rank.Result dense = core.run(VectorRank.class,
            new Rank.Input(input.query(), shortlist.stream().map(Rank.Match::text).toList(), limit)).await();
        return new Rank.Result(dense.matches().stream().map(match ->
            new Rank.Match(shortlist.get(match.index()).index(), match.text(), match.score())).toList());
    }
}
