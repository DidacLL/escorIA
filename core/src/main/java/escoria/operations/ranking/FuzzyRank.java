package escoria.operations.ranking;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.Rank;
import escoria.families.TextSimilarity;
import escoria.operations.similarity.EditDistanceSimilarity;
import java.util.Objects;
import java.util.function.Consumer;

/** Ranks whole candidate texts by normalized edit-distance similarity to the query. */
public class FuzzyRank extends Operation<Rank.Input, Rank.Result> implements Rank {
    public FuzzyRank(Core core) {
        super(core);
    }

    @Override
    public Rank.Result execute(Rank.Input input, Consumer<Rank.Result> output) {
        Objects.requireNonNull(input, "input");
        var candidates = input.candidates();
        var scores = new double[candidates.size()];
        var similarity = new EditDistanceSimilarity(core);
        int index = 0;
        for (String candidate : candidates) {
            scores[index++] = similarity.execute(
                new TextSimilarity.Input(input.query(), candidate), ignored -> {}).score();
        }
        return new Rank.Result(RankedPassages.order(candidates, scores, input.topK()).matches().stream()
            .map(match -> new Rank.Match(match.index(), match.text(), match.score())).toList());
    }
}
