package escoria.core.learning;

import escoria.callable.learning.Classification;
import escoria.callable.learning.ClassifyExamplesRequest;
import escoria.callable.learning.ClassifyNbRequest;
import escoria.callable.learning.FitNbRequest;
import escoria.callable.learning.LabeledText;
import escoria.callable.learning.NbLabel;
import escoria.callable.learning.NbModel;
import escoria.core.semantic.LexicalTokens;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

public final class Classifiers {
    private static final double NEAREST_TIE = 1e-12;
    private static final double NB_TIE = 1e-9;

    private Classifiers() {}

    public static Classification nearest(ClassifyExamplesRequest request, double minimum, double margin) {
        var query = Set.copyOf(LexicalTokens.tokens(request.text()));
        var scores = new HashMap<String, Double>();
        for (var example : request.examples()) {
            validateExample(example);
            var terms = Set.copyOf(LexicalTokens.tokens(example.text()));
            double score = query.isEmpty() || terms.isEmpty() ? 0 : LexicalTokens.jaccard(query, terms);
            scores.merge(example.label(), score, Math::max);
        }
        // A match must carry positive lexical evidence even when the owner sets the minimum to zero.
        return select(scores, Math.max(Math.nextUp(0.0), minimum), margin, NEAREST_TIE);
    }

    public static Classification naiveBayes(ClassifyExamplesRequest request, double minimumLogLead) {
        var fitted = fit(new FitNbRequest(request.examples()));
        return predict(new ClassifyNbRequest(request.text(), fitted), minimumLogLead);
    }

    public static NbModel fit(FitNbRequest request) {
        var labels = new HashMap<String, LabelCounts>();
        for (var example : request.examples()) {
            validateExample(example);
            var counts = labels.computeIfAbsent(example.label(), unused -> new LabelCounts());
            counts.documents = Math.incrementExact(counts.documents);
            for (String token : LexicalTokens.tokens(example.text())) {
                counts.terms.merge(token, 1L, Math::addExact);
            }
        }
        return new NbModel(labels.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(entry -> new NbLabel(entry.getKey(), entry.getValue().documents, entry.getValue().terms))
                .toList());
    }

    public static Classification predict(ClassifyNbRequest request, double minimumLogLead) {
        var vocabulary = new HashSet<String>();
        var labelTotals = new HashMap<String, Long>();
        long documents = 0;
        var labels = new ArrayList<>(request.model().labels());
        labels.sort(Comparator.comparing(NbLabel::label));
        for (var label : labels) {
            if (label.label().isBlank() || label.documentCount() <= 0) {
                throw new IllegalArgumentException("Expected a nonblank fitted label with a positive document count");
            }
            if (labelTotals.containsKey(label.label())) {
                throw new IllegalArgumentException("Duplicate fitted label: " + label.label());
            }
            long tokens = 0;
            for (var entry : label.termCounts().entrySet()) {
                String term = entry.getKey();
                if (!LexicalTokens.isNormalizedToken(term) || entry.getValue() <= 0) {
                    throw new IllegalArgumentException("Expected a canonical token with a positive count: " + term);
                }
                vocabulary.add(term);
                tokens = Math.addExact(tokens, entry.getValue());
            }
            labelTotals.put(label.label(), tokens);
            documents = Math.addExact(documents, label.documentCount());
        }

        var query = new TreeMap<String, Long>();
        for (String term : LexicalTokens.tokens(request.text())) {
            if (vocabulary.contains(term)) query.merge(term, 1L, Math::addExact);
        }
        if (query.isEmpty()) return new Classification(Optional.empty());

        var scores = new HashMap<String, Double>();
        double logDocuments = Math.log(documents);
        for (var label : labels) {
            double score = Math.log(label.documentCount()) - logDocuments;
            double normalizer = Math.log(labelTotals.get(label.label()).doubleValue() + vocabulary.size());
            for (var term : query.entrySet()) {
                double count = label.termCounts().getOrDefault(term.getKey(), 0L).doubleValue();
                score += term.getValue() * (Math.log((double) count + 1) - normalizer);
            }
            if (!Double.isFinite(score)) {
                throw new ArithmeticException("Nonfinite naive Bayes score for label: " + label.label());
            }
            scores.put(label.label(), score);
        }
        return select(scores, Double.NEGATIVE_INFINITY, minimumLogLead, NB_TIE);
    }

    private static Classification select(Map<String, Double> scores, double minimum, double margin,
                                         double tieTolerance) {
        String bestLabel = null;
        double best = Double.NEGATIVE_INFINITY;
        double runnerUp = Double.NEGATIVE_INFINITY;
        for (var entry : scores.entrySet()) {
            double score = entry.getValue();
            if (score > best) {
                runnerUp = best;
                best = score;
                bestLabel = entry.getKey();
            } else if (score > runnerUp) {
                runnerUp = score;
            }
        }
        double lead = best - runnerUp;
        if (bestLabel == null || best < minimum || lead <= tieTolerance || lead < margin) {
            return new Classification(Optional.empty());
        }
        return new Classification(Optional.of(bestLabel));
    }

    private static void validateExample(LabeledText example) {
        if (example.label().isBlank() || example.text().isBlank()) {
            throw new IllegalArgumentException("Expected a nonblank label and example text");
        }
    }

    private static final class LabelCounts {
        private long documents;
        private final HashMap<String, Long> terms = new HashMap<>();
    }
}
