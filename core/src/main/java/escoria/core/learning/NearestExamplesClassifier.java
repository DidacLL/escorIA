package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.Classification;
import escoria.callable.learning.ClassifyExamples;
import escoria.callable.learning.ClassifyExamplesRequest;
import escoria.callable.learning.LabeledText;
import escoria.core.semantic.LexicalText;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

final class NearestExamplesClassifier
        extends Operation<ClassifyExamplesRequest, Classification>
        implements ClassifyExamples {
    static final double TIE_TOLERANCE = 1e-12;

    private final double minimum;
    private final double margin;
    private final String unavailableReason;

    NearestExamplesClassifier(RuntimeBindings bindings, double minimum, double margin) {
        this(bindings, minimum, margin, null);
    }

    NearestExamplesClassifier(
            RuntimeBindings bindings, double minimum, double margin, String unavailableReason) {
        super(bindings);
        if (unavailableReason == null) {
            if (!Double.isFinite(minimum) || minimum < 0.0 || minimum > 1.0) {
                throw new IllegalArgumentException("'minimum' must be finite in [0.0, 1.0]");
            }
            if (!Double.isFinite(margin) || margin < 0.0 || margin > 1.0) {
                throw new IllegalArgumentException("'margin' must be finite in [0.0, 1.0]");
            }
        }
        this.minimum = minimum;
        this.margin = margin;
        this.unavailableReason = unavailableReason;
    }

    @Override
    protected Classification execute(ClassifyExamplesRequest input) {
        if (unavailableReason != null) {
            throw new IllegalStateException(unavailableReason);
        }
        if (input == null) {
            throw new IllegalArgumentException("ClassifyExamplesRequest must not be null");
        }
        for (LabeledText example : input.examples()) {
            if (example == null) {
                throw new IllegalArgumentException("LabeledText example must not be null");
            }
            if (example.label().isBlank()) {
                throw new IllegalArgumentException("Example label must not be blank");
            }
            if (example.text().isBlank()) {
                throw new IllegalArgumentException("Example text must not be blank");
            }
        }

        Set<String> queryTokens = LexicalText.distinctTokens(input.text());
        if (input.examples().isEmpty() || queryTokens.isEmpty()) {
            return new Classification(Optional.empty());
        }

        Map<String, Double> maxScoreByLabel = new LinkedHashMap<>();
        for (LabeledText example : input.examples()) {
            Set<String> exampleTokens = LexicalText.distinctTokens(example.text());
            double score = jaccard(queryTokens, exampleTokens);
            maxScoreByLabel.merge(example.label(), score, Math::max);
        }

        String bestLabel = null;
        double bestScore = -1.0;
        double secondScore = -1.0;
        for (Map.Entry<String, Double> entry : maxScoreByLabel.entrySet()) {
            double score = entry.getValue();
            if (score > bestScore) {
                secondScore = bestScore;
                bestScore = score;
                bestLabel = entry.getKey();
            } else if (score > secondScore) {
                secondScore = score;
            }
        }

        if (bestLabel == null || !(bestScore > 0.0) || bestScore < minimum) {
            return new Classification(Optional.empty());
        }
        if (maxScoreByLabel.size() == 1) {
            return new Classification(Optional.of(bestLabel));
        }

        double lead = bestScore - secondScore;
        if (lead > TIE_TOLERANCE && lead >= margin) {
            return new Classification(Optional.of(bestLabel));
        }
        return new Classification(Optional.empty());
    }

    private static double jaccard(Set<String> queryTokens, Set<String> exampleTokens) {
        if (queryTokens.isEmpty() || exampleTokens.isEmpty()) {
            return 0.0;
        }
        Set<String> smaller = queryTokens.size() <= exampleTokens.size() ? queryTokens : exampleTokens;
        Set<String> larger = smaller == queryTokens ? exampleTokens : queryTokens;
        int intersection = 0;
        for (String token : smaller) {
            if (larger.contains(token)) {
                intersection++;
            }
        }
        if (intersection == 0) {
            return 0.0;
        }
        int union = queryTokens.size() + exampleTokens.size() - intersection;
        return (double) intersection / (double) union;
    }
}
