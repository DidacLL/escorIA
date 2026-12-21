package escoria.operations.ranking;

import java.util.List;
import java.util.Map;

/** Shared BM25 scoring for inline and retained corpus statistics. */
final class Bm25 {
    private static final double SATURATION = 1.5;
    private static final double LENGTH_WEIGHT = 0.75;

    private Bm25() {}

    static double score(List<String> queryTerms, Map<String, Integer> frequencies,
                        int length, Map<String, Integer> documentFrequency,
                        int passageCount, double averageLength) {
        double score = 0.0;
        double lengthWeight = 1.0 - LENGTH_WEIGHT
            + LENGTH_WEIGHT * length / (averageLength == 0.0 ? 1.0 : averageLength);
        for (String term : queryTerms) {
            int occurrences = frequencies.getOrDefault(term, 0);
            if (occurrences == 0) continue;
            int passagesWithTerm = documentFrequency.get(term);
            double rarity = Math.log(1.0 + (passageCount - passagesWithTerm + 0.5)
                / (passagesWithTerm + 0.5));
            score += rarity * (occurrences * (SATURATION + 1.0))
                / (occurrences + SATURATION * lengthWeight);
        }
        return score;
    }
}
