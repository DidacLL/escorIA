package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextClassify;
import escoria.toolkit.ExampleStore;
import escoria.toolkit.TextProcessing;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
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
        List<TextClassify.Example> examples = ExampleStore.collect(input);
        if (examples.isEmpty()) {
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

        List<String> queryTokens = TextProcessing.tokenize(input.text());
        if (queryTokens.isEmpty() || vocabulary.isEmpty()) {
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
            for (String token : queryTokens) {
                int count = termCounts.getOrDefault(token, 0);
                logProb += Math.log((count + 1.0) / (totalTokens + vocabSize));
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

        double confidence = sumExp == 0.0 ? 0.0 : bestExp / sumExp;
        boolean abstained = logScores.size() > 1 && confidence < (1.0 / logScores.size() + 0.05);
        return new TextClassify.Result(abstained ? "" : bestLabel, confidence, abstained);
    }
}
