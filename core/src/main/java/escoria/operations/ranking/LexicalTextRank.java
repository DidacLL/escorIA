package escoria.operations.ranking;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextRank;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Ranks passages by normalized word overlap using BM25. */
public class LexicalTextRank extends Operation<TextRank.Input, TextRank.Result> implements TextRank {

    private static final double BM25_SATURATION = 1.5;
    private static final double BM25_LENGTH_WEIGHT = 0.75;

    public LexicalTextRank(Core core) {
        super(core);
    }

    @Override
    public TextRank.Result execute(TextRank.Input input, Consumer<TextRank.Result> output) {
        if (input == null) {
            return new TextRank.Result(List.of());
        }
        String query = input.query();
        List<String> candidates = input.candidates();
        if (candidates == null || candidates.isEmpty()) {
            return new TextRank.Result(List.of());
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

        return RankedPassages.order(candidates, scores, input.topK());
    }
}
