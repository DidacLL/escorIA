package escoria.routines.ranking;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.Rank;
import escoria.families.TextScoreMatrix;
import escoria.operations.ranking.RankedPassages;
import escoria.operations.similarity.EditDistanceScoreMatrix;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Ranks whole candidate texts by normalized edit-distance similarity via {@link EditDistanceScoreMatrix}. */
@Describe(title = "Fuzzy Rank", advanced = true, value = "Ranks texts by how closely their spelling matches the search query (tolerant of typos).")
public class FuzzyRankRoutine extends Routine<Rank.Input, Rank.Result> implements Rank {

    public FuzzyRankRoutine(Core core) {
        super(core);
    }

    @Override
    protected Rank.Result execute(Rank.Input input, Consumer<Rank.Result> output) {
        Objects.requireNonNull(input, "input");
        var candidates = input.candidates();
        if (candidates.isEmpty()) {
            return new Rank.Result(List.of());
        }
        // Compute the 1xN edit-distance similarity row in one batch and order descending.
        TextScoreMatrix.Result matrix = core.run(
            EditDistanceScoreMatrix.class,
            new TextScoreMatrix.Input(List.of(input.query()), candidates)
        ).await();
        return RankedPassages.order(candidates, matrix.scores()[0], input.topK());
    }
}
