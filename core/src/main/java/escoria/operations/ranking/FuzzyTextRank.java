package escoria.operations.ranking;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextRank;
import escoria.toolkit.TextProcessing;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

/** Ranks passages by typo-tolerant overlap of query words. */
public class FuzzyTextRank extends Operation<TextRank.Input, TextRank.Result> implements TextRank {

    public FuzzyTextRank(Core core) {
        super(core);
    }

    @Override
    public TextRank.Result execute(TextRank.Input input, Consumer<TextRank.Result> output) {
        if (input == null) {
            return new TextRank.Result(List.of());
        }
        String queryText = input.query();
        List<String> candidates = input.candidates();
        var query = new LinkedHashSet<>(TextProcessing.tokenize(queryText));
        if (query.isEmpty() || candidates == null) {
            return new TextRank.Result(List.of());
        }

        var scores = new double[candidates.size()];
        int candidateIndex = 0;
        for (String candidate : candidates) {
            var words = new LinkedHashSet<>(TextProcessing.tokenize(candidate));
            double total = 0.0;
            for (String token : query) {
                if (words.contains(token)) {
                    total += 1.0;
                    continue;
                }
                double best = 0.0;
                // A length difference is a lower bound on edits, so skip words that cannot win.
                for (String word : words) {
                    int length = Math.max(token.length(), word.length());
                    double bestPossible = 1.0 - (double) Math.abs(token.length() - word.length()) / length;
                    if (bestPossible > best) {
                        double similarity = 1.0 - (double) TextProcessing.levenshtein(token, word) / length;
                        best = Math.max(best, similarity);
                    }
                }
                total += best;
            }
            scores[candidateIndex++] = total / query.size();
        }

        return RankedPassages.order(candidates, scores, input.topK());
    }
}
