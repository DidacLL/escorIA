package escoria.operations.classification;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.PreparedClassify;
import escoria.toolkit.ComputationalStateStore;
import escoria.toolkit.TextProcessing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Objects;
import java.util.function.Consumer;

/** Classifies text against a fitted NaiveBayesFit.Model without refitting. */
@Describe(title = "Prepared Naive Bayes", advanced = true, value = "Assigns a category to text using a previously saved word-frequency model.")
public class FittedNaiveBayesClassify extends Operation<PreparedClassify.Input, PreparedClassify.Result>
        implements PreparedClassify {

    private static final double TIE_TOLERANCE = 1e-12;

    public FittedNaiveBayesClassify(Core core) {
        super(core);
    }

    @Override
    protected PreparedClassify.Result execute(PreparedClassify.Input input, Consumer<PreparedClassify.Result> output) {
        Objects.requireNonNull(input, "input");
        NaiveBayesFit.Model model;
        try {
            model = ComputationalStateStore.forApplicationRoot(core.getRoot()).load(
                    NaiveBayesFit.KIND, input.modelName(), NaiveBayesFit.METADATA, NaiveBayesFit.Model.class);
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot load classifier " + input.modelName(), failure);
        }
        return classify(model, input.text());
    }

    static PreparedClassify.Result classify(NaiveBayesFit.Model model, String text) {
        if (text == null || text.isBlank()
                || model == null || model.classes() == null || model.classes().isEmpty()
                || model.vocabularySize() <= 0) {
            return new PreparedClassify.Result("", 0.0, true);
        }

        // Keep only tokens present in the fitted vocabulary; abstain if no known terms appear.
        var rawTerms = TextProcessing.termFrequencies(text);
        var queryTerms = new HashMap<String, Integer>();
        for (var entry : rawTerms.entrySet()) {
            String term = entry.getKey();
            for (var stats : model.classes().values()) {
                if (stats != null && stats.termCounts() != null && stats.termCounts().getOrDefault(term, 0L) > 0L) {
                    queryTerms.put(term, entry.getValue());
                    break;
                }
            }
        }
        if (queryTerms.isEmpty()) {
            return new PreparedClassify.Result("", 0.0, true);
        }

        var labels = new ArrayList<String>(model.classes().size());
        var logScores = new double[model.classes().size()];
        double maxLogScore = Double.NEGATIVE_INFINITY;
        int idx = 0;

        // Compute Laplace-smoothed multinomial log-posterior for each class.
        for (var entry : model.classes().entrySet()) {
            String label = entry.getKey();
            NaiveBayesFit.ClassStatistics stats = entry.getValue();
            if (label == null || label.isBlank() || stats == null) {
                throw new IllegalArgumentException("Invalid NaiveBayes model statistics.");
            }
            double prior = stats.prior() > 0.0
                    ? stats.prior()
                    : (double) stats.exampleCount() / Math.max(1, model.exampleCount());
            if (prior <= 0.0) {
                throw new IllegalArgumentException("Invalid class prior for label " + label);
            }
            double logProb = Math.log(prior);
            double denom = (double) stats.tokenCount() + model.vocabularySize();
            for (var term : queryTerms.entrySet()) {
                long count = stats.termCounts() == null ? 0L : stats.termCounts().getOrDefault(term.getKey(), 0L);
                logProb += term.getValue() * Math.log((count + 1.0) / denom);
            }
            labels.add(label);
            logScores[idx] = logProb;
            if (logProb > maxLogScore) {
                maxLogScore = logProb;
            }
            idx++;
        }

        // Abstain on near-ties within tolerance instead of picking an arbitrary class.
        int tiedCount = 0;
        int bestIndex = 0;
        for (int i = 0; i < logScores.length; i++) {
            if (logScores[i] == maxLogScore) {
                bestIndex = i;
            }
            if (maxLogScore - logScores[i] <= TIE_TOLERANCE) {
                tiedCount++;
                if (tiedCount > 1) {
                    return new PreparedClassify.Result("", 0.0, true);
                }
            }
        }

        // Shift log-scores by maxLogScore before softmax for numerical stability.
        float[] shiftedLogits = new float[logScores.length];
        for (int i = 0; i < logScores.length; i++) {
            double shifted = Math.max(-1e30, logScores[i] - maxLogScore);
            shiftedLogits[i] = (float) shifted;
        }
        double[] probabilities = TextProcessing.softmax(shiftedLogits);
        double bestProbability = Math.max(0.0, Math.min(1.0, probabilities[bestIndex]));
        return new PreparedClassify.Result(labels.get(bestIndex), bestProbability, false);
    }
}
