package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextRank;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

/** Ranks passages by typo-tolerant matching of query words. */
public class FuzzyTextRank extends Operation<TextRank.Input, TextRank.Result> implements TextRank {

    public FuzzyTextRank(Core core) {
        super(core);
    }

    @Override
    public TextRank.Result execute(TextRank.Input input, Consumer<TextRank.Result> output) {
        var query = new LinkedHashSet<>(TextProcessing.tokenize(input.query()));
        if (query.isEmpty() || input.candidates() == null) {
            return new TextRank.Result(List.of());
        }

        var scored = new ArrayList<TextRank.Match>(input.candidates().size());
        for (int i = 0; i < input.candidates().size(); i++) {
            String candidate = input.candidates().get(i);
            var words = new LinkedHashSet<>(TextProcessing.tokenize(candidate));
            double total = 0.0;
            for (String token : query) {
                if (words.contains(token)) {
                    total += 1.0;
                    continue;
                }
                double best = 0.0;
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
            scored.add(new TextRank.Match(i, candidate, total / query.size()));
        }

        scored.sort(Comparator.comparingDouble(TextRank.Match::score).reversed().thenComparingInt(TextRank.Match::index));
        int limit = input.topK() > 0 ? Math.min(input.topK(), scored.size()) : scored.size();
        return new TextRank.Result(List.copyOf(scored.subList(0, limit)));
    }
}
