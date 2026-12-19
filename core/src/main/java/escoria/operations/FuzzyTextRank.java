package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextRank;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * Edit-distance and fuzzy token-overlap ranking over candidate passages (handles typos and morphological variation).
 */
public class FuzzyTextRank extends Operation<TextRank.Input, TextRank.Result> implements TextRank {

    public FuzzyTextRank(Core core) {
        super(core);
    }

    @Override
    public TextRank.Result execute(TextRank.Input input, Consumer<TextRank.Result> output) {
        if (input == null || input.candidates() == null || input.candidates().isEmpty()) {
            return new TextRank.Result(List.of());
        }
        List<String> queryTokens = TextProcessing.tokenize(input.query());
        var scored = new ArrayList<TextRank.Match>(input.candidates().size());

        for (int i = 0; i < input.candidates().size(); i++) {
            String candidate = input.candidates().get(i);
            List<String> candTokens = TextProcessing.tokenize(candidate);
            double tokenScore = 0.0;
            if (!queryTokens.isEmpty() && !candTokens.isEmpty()) {
                for (String qt : queryTokens) {
                    double best = 0.0;
                    for (String ct : candTokens) {
                        double sim = TextProcessing.normalizedSimilarity(qt, ct);
                        if (sim > best) {
                            best = sim;
                        }
                    }
                    tokenScore += best;
                }
                tokenScore /= queryTokens.size();
            }
            double wholeScore = TextProcessing.normalizedSimilarity(input.query(), candidate);
            double combined = 0.7 * tokenScore + 0.3 * wholeScore;
            scored.add(new TextRank.Match(i, candidate, combined));
        }

        scored.sort(Comparator.comparingDouble(TextRank.Match::score).reversed()
            .thenComparingInt(TextRank.Match::index));
        int limit = input.topK() > 0 ? Math.min(input.topK(), scored.size()) : scored.size();
        return new TextRank.Result(List.copyOf(scored.subList(0, limit)));
    }
}
