package escoria.operations.ranking;

import escoria.families.Rank;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/** Orders scores from the ranking Operations while preserving original passage positions. */
public final class RankedPassages {

    private static final Comparator<Rank.Match> BEST_FIRST =
        Comparator.comparingDouble(Rank.Match::score).reversed().thenComparingInt(Rank.Match::index);

    private RankedPassages() {}

    /** Orders scores from any ranking method. Equal scores retain the original input order. */
    public static Rank.Result order(List<String> candidates, double[] scores, int topK) {
        if (candidates.size() != scores.length) {
            throw new IllegalArgumentException("Expected one score per candidate.");
        }
        var matches = topK > 0 && topK < scores.length
            ? topMatches(candidates, scores, topK)
            : allMatches(candidates, scores);
        matches.sort(BEST_FIRST);
        return new Rank.Result(List.copyOf(matches));
    }

    private static ArrayList<Rank.Match> allMatches(List<String> candidates, double[] scores) {
        var matches = new ArrayList<Rank.Match>(candidates.size());
        int index = 0;
        for (String text : candidates) {
            matches.add(new Rank.Match(index, text, scores[index]));
            index++;
        }
        return matches;
    }

    private static ArrayList<Rank.Match> topMatches(List<String> candidates, double[] scores, int limit) {
        // Keep only the best few matches. The head is the first to be displaced by a better score.
        var best = new PriorityQueue<Rank.Match>(limit, BEST_FIRST.reversed());
        int index = 0;
        for (String text : candidates) {
            if (best.size() < limit) {
                best.add(new Rank.Match(index, text, scores[index]));
            } else if (Double.compare(scores[index], best.element().score()) > 0) {
                best.remove();
                best.add(new Rank.Match(index, text, scores[index]));
            }
            index++;
        }
        return new ArrayList<>(best);
    }
}
