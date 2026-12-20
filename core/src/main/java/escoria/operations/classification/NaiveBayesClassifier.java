package escoria.operations.classification;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextClassify;
import escoria.toolkit.TextProcessing;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Classifies text using the word frequencies of each label. */
public class NaiveBayesClassifier extends Operation<TextClassify.Input, TextClassify.Result> implements TextClassify {

    private static final double TIE_TOLERANCE = 1e-12;

    public NaiveBayesClassifier(Core core) {
        super(core);
    }

    @Override
    public TextClassify.Result execute(TextClassify.Input input, Consumer<TextClassify.Result> output) {
        return classify(input.text(), input.examples());
    }

    private static TextClassify.Result classify(String text, List<TextClassify.Example> examples) {
        if (examples == null || examples.isEmpty()) {
            return new TextClassify.Result("", 0.0, true);
        }

        var examplesPerLabel = new HashMap<String, Integer>();
        var tokensPerLabel = new HashMap<String, Integer>();
        var termCountsPerLabel = new HashMap<String, Map<String, Integer>>();
        var vocabulary = new HashSet<String>();

        for (var example : examples) {
            String label = example.label();
            examplesPerLabel.merge(label, 1, Integer::sum);
            var termCounts = termCountsPerLabel.computeIfAbsent(label, k -> new HashMap<>());
            for (String token : TextProcessing.tokenize(example.text())) {
                vocabulary.add(token);
                termCounts.merge(token, 1, Integer::sum);
                tokensPerLabel.merge(label, 1, Integer::sum);
            }
        }

        // Words outside the training vocabulary cannot provide evidence for either label.
        var queryTerms = TextProcessing.termFrequencies(text);
        queryTerms.keySet().retainAll(vocabulary);
        if (queryTerms.isEmpty()) {
            return new TextClassify.Result("", 0.0, true);
        }

        int exampleCount = examples.size();
        int vocabularySize = vocabulary.size();
        // Add log probabilities so scoring a long query does not underflow.
        var logScores = new HashMap<String, Double>();
        double highestLogScore = Double.NEGATIVE_INFINITY;

        for (var entry : examplesPerLabel.entrySet()) {
            String label = entry.getKey();
            double logProbability = Math.log((double) entry.getValue() / exampleCount);
            int totalTokens = tokensPerLabel.getOrDefault(label, 0);
            var termCounts = termCountsPerLabel.get(label);
            for (var term : queryTerms.entrySet()) {
                int count = termCounts.getOrDefault(term.getKey(), 0);
                logProbability += term.getValue() * Math.log((count + 1.0) / (totalTokens + vocabularySize));
            }
            logScores.put(label, logProbability);
            if (logProbability > highestLogScore) {
                highestLogScore = logProbability;
            }
        }

        double sumOfRelativeScores = 0.0;
        String bestLabel = "";
        double winningRelativeScore = -1.0;
        for (var entry : logScores.entrySet()) {
            double relativeScore = Math.exp(entry.getValue() - highestLogScore);
            sumOfRelativeScores += relativeScore;
            if (relativeScore > winningRelativeScore) {
                winningRelativeScore = relativeScore;
                bestLabel = entry.getKey();
            }
        }

        double winningLogScore = highestLogScore;
        boolean tied = logScores.values().stream()
            .filter(score -> Math.abs(score - winningLogScore) <= TIE_TOLERANCE)
            .limit(2).count() > 1;
        double score = Math.min(1.0, winningRelativeScore / sumOfRelativeScores);
        return new TextClassify.Result(tied ? "" : bestLabel, score, tied);
    }
}
