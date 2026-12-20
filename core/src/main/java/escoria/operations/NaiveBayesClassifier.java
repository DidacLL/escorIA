package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextClassify;
import escoria.toolkit.TextProcessing;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Multinomial Naive Bayes classifier with Laplace smoothing over retained and/or inline examples.
 */
public class NaiveBayesClassifier extends Operation<TextClassify.Input, TextClassify.Result>
    implements TextClassify {

    public NaiveBayesClassifier(Core core) {
        super(core);
    }

    @Override
    public TextClassify.Result execute(TextClassify.Input input, Consumer<TextClassify.Result> output) {
        var examples = input.examples();
        if (examples == null || examples.isEmpty()) {
            return new TextClassify.Result("", 0.0, true);
        }

        var classDocCount = new HashMap<String, Integer>();
        var classTokenTotals = new HashMap<String, Integer>();
        var classTermCounts = new HashMap<String, Map<String, Integer>>();
        var vocabulary = new HashSet<String>();

        for (var ex : examples) {
            String label = ex.label();
            classDocCount.merge(label, 1, Integer::sum);
            var termCounts = classTermCounts.computeIfAbsent(label, k -> new HashMap<>());
            for (String token : TextProcessing.tokenize(ex.text())) {
                vocabulary.add(token);
                termCounts.merge(token, 1, Integer::sum);
                classTokenTotals.merge(label, 1, Integer::sum);
            }
        }

        var queryTerms = TextProcessing.termFrequencies(input.text());
        queryTerms.keySet().retainAll(vocabulary);
        if (queryTerms.isEmpty()) {
            return new TextClassify.Result("", 0.0, true);
        }

        int totalDocs = examples.size();
        int vocabSize = vocabulary.size();
        var logScores = new HashMap<String, Double>();
        double maxLog = Double.NEGATIVE_INFINITY;

        for (var entry : classDocCount.entrySet()) {
            String label = entry.getKey();
            double logProb = Math.log((double) entry.getValue() / totalDocs);
            int totalTokens = classTokenTotals.getOrDefault(label, 0);
            var termCounts = classTermCounts.get(label);
            for (var term : queryTerms.entrySet()) {
                int count = termCounts.getOrDefault(term.getKey(), 0);
                logProb += term.getValue() * Math.log((count + 1.0) / (totalTokens + vocabSize));
            }
            logScores.put(label, logProb);
            if (logProb > maxLog) {
                maxLog = logProb;
            }
        }

        double sumExp = 0.0;
        String bestLabel = "";
        double bestExp = -1.0;
        for (var entry : logScores.entrySet()) {
            double e = Math.exp(entry.getValue() - maxLog);
            sumExp += e;
            if (e > bestExp) {
                bestExp = e;
                bestLabel = entry.getKey();
            }
        }

        double winningLogScore = maxLog;
        boolean tied = logScores.values().stream()
            .filter(score -> Math.abs(score - winningLogScore) <= 1e-12)
            .limit(2).count() > 1;
        double score = Math.min(1.0, bestExp / sumExp);
        return new TextClassify.Result(tied ? "" : bestLabel, score, tied);
    }
}
