package escoria.toolkit;

import escoria.families.TextClassify;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Classifies text against examples supplied by the caller. Declare labels in those examples. */
public final class TextClassification {

    private static final double TIE_TOLERANCE = 1e-12;

    private TextClassification() {}

    /** Uses per-label word frequencies with Laplace smoothing. Tied labels yield an abstention. */
    public static TextClassify.Result naiveBayes(String text, List<TextClassify.Example> examples) {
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

    /** Uses the nearest example in TF-IDF space. Ties across labels yield an abstention. */
    public static TextClassify.Result nearestExample(String text, List<TextClassify.Example> labeledExamples) {
        var query = TextProcessing.termFrequencies(text);
        if (query.isEmpty() || labeledExamples == null || labeledExamples.isEmpty()) {
            return new TextClassify.Result("", 0.0, true);
        }

        var examples = new ArrayList<Map<String, Integer>>(labeledExamples.size());
        var documentFrequency = new HashMap<String, Integer>();
        for (var example : labeledExamples) {
            var terms = TextProcessing.termFrequencies(example.text());
            examples.add(terms);
            for (String term : terms.keySet()) {
                documentFrequency.merge(term, 1, Integer::sum);
            }
        }
        // Both sides of the cosine comparison are weighted by IDF, so each product uses IDF squared.
        var weights = new HashMap<String, Double>();
        for (var entry : documentFrequency.entrySet()) {
            double inverseFrequency = 1.0 + Math.log((1.0 + examples.size()) / (1.0 + entry.getValue()));
            weights.put(entry.getKey(), inverseFrequency * inverseFrequency);
        }

        double queryNorm = normSquared(query, weights);
        if (queryNorm == 0.0) {
            return new TextClassify.Result("", 0.0, true);
        }
        String label = "";
        double best = 0.0;
        boolean tied = false;
        for (int i = 0; i < examples.size(); i++) {
            var terms = examples.get(i);
            double exampleNorm = normSquared(terms, weights);
            if (exampleNorm == 0.0) {
                continue;
            }

            double dot = 0.0;
            for (var term : query.entrySet()) {
                int count = terms.getOrDefault(term.getKey(), 0);
                if (count != 0) {
                    dot += (double) term.getValue() * count * weights.get(term.getKey());
                }
            }
            double score = Math.min(1.0, dot / Math.sqrt(queryNorm * exampleNorm));
            String candidate = labeledExamples.get(i).label();
            if (score > best + TIE_TOLERANCE) {
                label = candidate;
                best = score;
                tied = false;
            } else if (score > 0.0 && Math.abs(score - best) <= 1e-12 && !candidate.equals(label)) {
                tied = true;
            }
        }
        boolean abstained = best == 0.0 || tied;
        return new TextClassify.Result(abstained ? "" : label, best, abstained);
    }

    private static double normSquared(Map<String, Integer> terms, Map<String, Double> weights) {
        double norm = 0.0;
        for (var term : terms.entrySet()) {
            norm += (double) term.getValue() * term.getValue() * weights.getOrDefault(term.getKey(), 0.0);
        }
        return norm;
    }
}
