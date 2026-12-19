package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextRank;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Fast model-free BM25 lexical ranking over candidate passages.
 */
public class LexicalTextRank extends Operation<TextRank.Input, TextRank.Result> implements TextRank {

    private static final double K1 = 1.5;
    private static final double B = 0.75;

    public LexicalTextRank(Core core) {
        super(core);
    }

    @Override
    public TextRank.Result execute(TextRank.Input input, Consumer<TextRank.Result> output) {
        if (input == null || input.candidates() == null || input.candidates().isEmpty()) {
            return new TextRank.Result(List.of());
        }
        List<String> queryTerms = TextProcessing.tokenize(input.query());
        List<String> candidates = input.candidates();
        int n = candidates.size();

        var docTfs = new ArrayList<Map<String, Integer>>(n);
        var docLengths = new int[n];
        var docFreq = new HashMap<String, Integer>();
        double totalLength = 0.0;

        for (int i = 0; i < n; i++) {
            Map<String, Integer> tf = TextProcessing.termFrequencies(candidates.get(i));
            docTfs.add(tf);
            int len = tf.values().stream().mapToInt(Integer::intValue).sum();
            docLengths[i] = len;
            totalLength += len;
            for (String term : tf.keySet()) {
                docFreq.merge(term, 1, Integer::sum);
            }
        }
        double avgLen = n == 0 || totalLength == 0.0 ? 1.0 : totalLength / n;

        var scored = new ArrayList<TextRank.Match>(n);
        for (int i = 0; i < n; i++) {
            Map<String, Integer> tf = docTfs.get(i);
            double score = 0.0;
            for (String term : queryTerms) {
                int f = tf.getOrDefault(term, 0);
                if (f == 0) {
                    continue;
                }
                int df = docFreq.getOrDefault(term, 0);
                double idf = Math.log(1.0 + (n - df + 0.5) / (df + 0.5));
                double denom = f + K1 * (1.0 - B + B * docLengths[i] / avgLen);
                score += idf * (f * (K1 + 1.0)) / denom;
            }
            scored.add(new TextRank.Match(i, candidates.get(i), score));
        }

        scored.sort(Comparator.comparingDouble(TextRank.Match::score).reversed()
            .thenComparingInt(TextRank.Match::index));
        int limit = input.topK() > 0 ? Math.min(input.topK(), scored.size()) : scored.size();
        return new TextRank.Result(List.copyOf(scored.subList(0, limit)));
    }
}
