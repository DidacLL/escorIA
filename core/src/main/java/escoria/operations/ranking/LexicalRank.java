package escoria.operations.ranking;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.Rank;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Ranks passages by normalized word overlap using BM25. */
@Describe(title = "Lexical Rank", advanced = true, value = "Ranks a list of texts from most to least relevant to a search query using keyword matching.")
public class LexicalRank extends Operation<Rank.Input, Rank.Result> implements Rank {

    public LexicalRank(Core core) {
        super(core);
    }

    @Override
    protected Rank.Result execute(Rank.Input input, Consumer<Rank.Result> output) {
        java.util.Objects.requireNonNull(input, "input");
        String query = input.query();
        List<String> candidates = input.candidates();
        if (candidates.isEmpty()) {
            return new Rank.Result(List.of());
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
            scores[i] = Bm25.score(queryTerms, passageTerms.get(i), passageLengths[i],
                documentFrequency, passageCount, averageLength);
        }

        return RankedPassages.order(candidates, scores, input.topK());
    }
}
