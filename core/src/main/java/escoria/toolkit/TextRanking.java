package escoria.toolkit;

import escoria.families.TextRank;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** Ranks an existing list of passages. Each match keeps the passage's index in that list. */
public final class TextRanking {

    private static final double BM25_SATURATION = 1.5;
    private static final double BM25_LENGTH_WEIGHT = 0.75;

    private static final Comparator<TextRank.Match> BEST_FIRST =
        Comparator.comparingDouble(TextRank.Match::score).reversed().thenComparingInt(TextRank.Match::index);

    private TextRanking() {}

    /** Use when matching exact normalized words. A nonpositive topK returns the whole ranking. */
    public static List<TextRank.Match> bm25(String query, List<String> candidates, int topK) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<String> queryTerms = TextProcessing.tokenize(query);
        int passageCount = candidates.size();

        // BM25 compares token frequency with both corpus rarity and passage length.
        var passageTerms = new ArrayList<Map<String, Integer>>(passageCount);
        var passageLengths = new int[passageCount];
        var documentFrequency = new HashMap<String, Integer>();
        double totalLength = 0.0;

        int passageIndex = 0;
        for (String passage : candidates) {
            var frequencies = TextProcessing.termFrequencies(passage);
            passageTerms.add(frequencies);
            int length = frequencies.values().stream().mapToInt(Integer::intValue).sum();
            passageLengths[passageIndex++] = length;
            totalLength += length;
            for (String term : frequencies.keySet()) {
                documentFrequency.merge(term, 1, Integer::sum);
            }
        }
        double averageLength = totalLength == 0.0 ? 1.0 : totalLength / passageCount;

        var scores = new double[passageCount];
        for (int i = 0; i < passageCount; i++) {
            Map<String, Integer> frequencies = passageTerms.get(i);
            double score = 0.0;
            for (String term : queryTerms) {
                int occurrences = frequencies.getOrDefault(term, 0);
                if (occurrences == 0) {
                    continue;
                }
                int passagesWithTerm = documentFrequency.get(term);
                double rarity = Math.log(
                    1.0 + (passageCount - passagesWithTerm + 0.5) / (passagesWithTerm + 0.5)
                );
                double lengthWeight = 1.0 - BM25_LENGTH_WEIGHT
                    + BM25_LENGTH_WEIGHT * passageLengths[i] / averageLength;
                score += rarity * (occurrences * (BM25_SATURATION + 1.0))
                    / (occurrences + BM25_SATURATION * lengthWeight);
            }
            scores[i] = score;
        }

        return rank(candidates, scores, topK);
    }

    /** Use for typo-tolerant matching. Scores measure word overlap with edit distance. */
    public static List<TextRank.Match> fuzzy(String queryText, List<String> candidates, int topK) {
        var query = new LinkedHashSet<>(TextProcessing.tokenize(queryText));
        if (query.isEmpty() || candidates == null) {
            return List.of();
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

        return rank(candidates, scores, topK);
    }

    /** Orders scores from any ranking method. Equal scores retain the original input order. */
    public static List<TextRank.Match> rank(List<String> candidates, double[] scores, int topK) {
        if (candidates.size() != scores.length) {
            throw new IllegalArgumentException("Expected one score per candidate.");
        }
        var matches = topK > 0 && topK < scores.length
            ? topMatches(candidates, scores, topK)
            : allMatches(candidates, scores);
        matches.sort(BEST_FIRST);
        return List.copyOf(matches);
    }

    private static ArrayList<TextRank.Match> allMatches(List<String> candidates, double[] scores) {
        var matches = new ArrayList<TextRank.Match>(candidates.size());
        int index = 0;
        for (String text : candidates) {
            matches.add(new TextRank.Match(index, text, scores[index]));
            index++;
        }
        return matches;
    }

    private static ArrayList<TextRank.Match> topMatches(List<String> candidates, double[] scores, int limit) {
        // Keep only the best few matches. The head is the first to be displaced by a better score.
        var best = new PriorityQueue<TextRank.Match>(limit, BEST_FIRST.reversed());
        int index = 0;
        for (String text : candidates) {
            if (best.size() < limit) {
                best.add(new TextRank.Match(index, text, scores[index]));
            } else if (Double.compare(scores[index], best.element().score()) > 0) {
                best.remove();
                best.add(new TextRank.Match(index, text, scores[index]));
            }
            index++;
        }
        return new ArrayList<>(best);
    }
}
