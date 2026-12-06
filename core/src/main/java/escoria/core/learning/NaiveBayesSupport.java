package escoria.core.learning;

import escoria.callable.learning.Classification;
import escoria.callable.learning.LabeledText;
import escoria.callable.learning.NbLabel;
import escoria.callable.learning.NbModel;
import escoria.core.semantic.LexicalText;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

final class NaiveBayesSupport {
    static final double TIE_TOLERANCE = 1e-9;

    private NaiveBayesSupport() {}

    private static final class LabelAccumulator {
        long documentCount;
        final Map<String, Long> termCounts = new TreeMap<>();
    }

    record PreparedClass(
            String label,
            long documentCount,
            long totalTokens,
            Map<String, Long> termCounts) {}

    record PreparedModel(
            List<PreparedClass> classes,
            Set<String> vocabulary,
            long totalDocuments) {}

    static NbModel fit(List<LabeledText> examples) {
        if (examples == null) {
            throw new IllegalArgumentException("examples must not be null");
        }
        Map<String, LabelAccumulator> accumulators = new TreeMap<>();
        for (LabeledText example : examples) {
            if (example == null) {
                throw new IllegalArgumentException("LabeledText example must not be null");
            }
            if (example.label().isBlank()) {
                throw new IllegalArgumentException("Example label must not be blank");
            }
            if (example.text().isBlank()) {
                throw new IllegalArgumentException("Example text must not be blank");
            }
            LabelAccumulator accumulator = accumulators.computeIfAbsent(
                    example.label(), ignored -> new LabelAccumulator());
            accumulator.documentCount = Math.addExact(accumulator.documentCount, 1L);
            for (String token : LexicalText.tokenize(example.text())) {
                accumulator.termCounts.merge(token, 1L, Math::addExact);
            }
        }
        if (accumulators.isEmpty()) {
            return new NbModel(List.of());
        }
        List<NbLabel> labels = new ArrayList<>(accumulators.size());
        for (Map.Entry<String, LabelAccumulator> entry : accumulators.entrySet()) {
            LabelAccumulator acc = entry.getValue();
            labels.add(new NbLabel(entry.getKey(), acc.documentCount, acc.termCounts));
        }
        return new NbModel(labels);
    }

    static PreparedModel prepare(NbModel model) {
        if (model == null) {
            throw new IllegalArgumentException("NbModel must not be null");
        }
        if (model.labels().isEmpty()) {
            return new PreparedModel(List.of(), Set.of(), 0L);
        }

        Set<String> seenLabels = new HashSet<>();
        long totalDocuments = 0L;
        Set<String> vocabulary = new TreeSet<>();
        List<PreparedClass> classes = new ArrayList<>(model.labels().size());

        for (NbLabel labelEntry : model.labels()) {
            if (labelEntry == null) {
                throw new IllegalArgumentException("NbLabel must not be null");
            }
            String label = labelEntry.label();
            if (label.isBlank()) {
                throw new IllegalArgumentException("NbLabel label must not be blank");
            }
            if (!seenLabels.add(label)) {
                throw new IllegalArgumentException("Duplicate label in NbModel: " + label);
            }
            if (labelEntry.documentCount() <= 0L) {
                throw new IllegalArgumentException(
                        "NbLabel documentCount must be positive for label: " + label);
            }
            totalDocuments = Math.addExact(totalDocuments, labelEntry.documentCount());

            Map<String, Long> sortedTerms = new TreeMap<>();
            List<String> keys = new ArrayList<>(labelEntry.termCounts().keySet());
            keys.sort(String::compareTo);
            long classTokenCount = 0L;
            for (String term : keys) {
                if (!LexicalText.isCanonicalToken(term)) {
                    throw new IllegalArgumentException(
                            "Non-canonical NB term '" + term + "' for label: " + label);
                }
                Long count = labelEntry.termCounts().get(term);
                if (count == null || count <= 0L) {
                    throw new IllegalArgumentException(
                            "NB term count must be positive for term '" + term + "' in label: " + label);
                }
                classTokenCount = Math.addExact(classTokenCount, count);
                vocabulary.add(term);
                sortedTerms.put(term, count);
            }

            classes.add(new PreparedClass(
                    label,
                    labelEntry.documentCount(),
                    classTokenCount,
                    Map.copyOf(new HashMap<>(sortedTerms))));
        }

        classes.sort(Comparator.comparing(PreparedClass::label));
        return new PreparedModel(List.copyOf(classes), Set.copyOf(vocabulary), totalDocuments);
    }

    static Classification classify(String queryText, PreparedModel model, double minimumLogLead) {
        if (queryText == null) {
            throw new IllegalArgumentException("Query text must not be null");
        }
        if (model.classes().isEmpty() || model.vocabulary().isEmpty()) {
            return new Classification(Optional.empty());
        }

        Map<String, Long> knownQueryTerms = new TreeMap<>();
        for (String token : LexicalText.tokenize(queryText)) {
            if (model.vocabulary().contains(token)) {
                knownQueryTerms.merge(token, 1L, Math::addExact);
            }
        }
        if (knownQueryTerms.isEmpty()) {
            return new Classification(Optional.empty());
        }

        double logTotalDocuments = Math.log((double) model.totalDocuments());
        double vocabSize = (double) model.vocabulary().size();

        String bestLabel = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        double secondScore = Double.NEGATIVE_INFINITY;

        for (PreparedClass candidate : model.classes()) {
            double score = Math.log((double) candidate.documentCount()) - logTotalDocuments;
            double logDenominator = Math.log((double) candidate.totalTokens() + vocabSize);
            for (Map.Entry<String, Long> termEntry : knownQueryTerms.entrySet()) {
                long nCt = candidate.termCounts().getOrDefault(termEntry.getKey(), 0L);
                double termLogLikelihood = Math.log((double) nCt + 1.0) - logDenominator;
                score += (double) termEntry.getValue() * termLogLikelihood;
            }
            if (!Double.isFinite(score)) {
                throw new IllegalStateException("Non-finite naive Bayes score for label: " + candidate.label());
            }
            if (bestLabel == null || score > bestScore) {
                secondScore = bestScore;
                bestScore = score;
                bestLabel = candidate.label();
            } else if (score > secondScore) {
                secondScore = score;
            }
        }

        if (model.classes().size() == 1) {
            return new Classification(Optional.of(bestLabel));
        }

        double lead = bestScore - secondScore;
        if (!Double.isFinite(lead)) {
            throw new IllegalStateException("Non-finite naive Bayes score lead");
        }
        if (lead > TIE_TOLERANCE && lead >= minimumLogLead) {
            return new Classification(Optional.of(bestLabel));
        }
        return new Classification(Optional.empty());
    }
}
