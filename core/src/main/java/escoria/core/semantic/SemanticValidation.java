package escoria.core.semantic;

import escoria.callable.semantic.Score;
import escoria.callable.semantic.ScoredId;
import escoria.callable.semantic.SparseText;
import escoria.callable.semantic.TextCandidate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Shared validation, scoring, alias matching, and stable sorting helpers for semantic selection Operations. */
final class SemanticValidation {
    private SemanticValidation() {}

    static String requireNonBlank(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " must not be blank");
        }
        return value;
    }

    static void validateNonNegativeLimit(int limit) {
        if (limit < 0) {
            throw new IllegalArgumentException("limit must be >= 0, got: " + limit);
        }
    }

    static void validateCandidates(List<TextCandidate> candidates) {
        Objects.requireNonNull(candidates, "candidates");
        Set<String> seenIds = new HashSet<>();
        for (TextCandidate candidate : candidates) {
            Objects.requireNonNull(candidate, "candidate");
            String id = requireNonBlank(candidate.id(), "candidate id");
            if (!seenIds.add(id)) {
                throw new IllegalArgumentException("Duplicate candidate id: " + id);
            }
            requireNonBlank(candidate.text(), "candidate text for id '" + id + "'");
            for (String alias : candidate.aliases()) {
                requireNonBlank(alias, "candidate alias for id '" + id + "'");
            }
        }
    }

    static void validateSparseText(SparseText sparse, String label) {
        Objects.requireNonNull(sparse, label);
        String previous = null;
        for (String term : sparse.terms()) {
            if (!LexicalText.isCanonicalToken(term)) {
                throw new IllegalArgumentException(
                        label + " contains non-canonical token: " + (term == null ? "null" : "'" + term + "'"));
            }
            if (previous != null && previous.compareTo(term) >= 0) {
                throw new IllegalArgumentException(
                        label + " terms must be strictly sorted and distinct: '" + previous + "' before '" + term + "'");
            }
            previous = term;
        }
    }

    static double jaccardPair(Set<String> left, Set<String> right) {
        if (left.isEmpty() && right.isEmpty()) {
            return 1.0;
        }
        return jaccardRelevance(left, right);
    }

    static double jaccardRelevance(Set<String> queryTokens, Set<String> candidateTokens) {
        if (queryTokens.isEmpty() || candidateTokens.isEmpty()) {
            return 0.0;
        }
        Set<String> smaller = queryTokens.size() <= candidateTokens.size() ? queryTokens : candidateTokens;
        Set<String> larger = smaller == queryTokens ? candidateTokens : queryTokens;
        int intersection = 0;
        for (String token : smaller) {
            if (larger.contains(token)) {
                intersection++;
            }
        }
        int union = queryTokens.size() + candidateTokens.size() - intersection;
        return (double) intersection / union;
    }

    static double jaccardRelevanceSortedLists(List<String> queryTerms, List<String> candidateTerms) {
        if (queryTerms.isEmpty() || candidateTerms.isEmpty()) {
            return 0.0;
        }
        int i = 0;
        int j = 0;
        int intersection = 0;
        while (i < queryTerms.size() && j < candidateTerms.size()) {
            int cmp = queryTerms.get(i).compareTo(candidateTerms.get(j));
            if (cmp == 0) {
                intersection++;
                i++;
                j++;
            } else if (cmp < 0) {
                i++;
            } else {
                j++;
            }
        }
        int union = queryTerms.size() + candidateTerms.size() - intersection;
        return (double) intersection / union;
    }

    static double dotProduct(float[] left, float[] right) {
        if (left.length != right.length) {
            throw new IllegalArgumentException("Vector dimension mismatch: " + left.length + " vs " + right.length);
        }
        double dot = 0.0;
        for (int i = 0; i < left.length; i++) {
            dot += (double) left[i] * right[i];
        }
        if (!Double.isFinite(dot)) {
            throw new IllegalStateException("Non-finite dot product: " + dot);
        }
        return dot;
    }

    static List<ScoredId> rankDescendingStable(List<ScoredId> scored) {
        for (ScoredId item : scored) {
            Score score = item.score();
            if (!Double.isFinite(score.value())) {
                throw new IllegalStateException("Non-finite score for candidate '" + item.id() + "': " + score.value());
            }
        }
        var sorted = new ArrayList<>(scored);
        sorted.sort(Comparator.comparingDouble((ScoredId s) -> s.score().value()).reversed());
        return List.copyOf(sorted);
    }

    static List<String> resolveExactAliases(String query, List<TextCandidate> candidates) {
        String normalizedQuery = LexicalText.normalize(query);
        var matchedIds = new ArrayList<String>();
        for (TextCandidate candidate : candidates) {
            boolean matches = LexicalText.normalize(candidate.text()).equals(normalizedQuery);
            if (!matches) {
                for (String alias : candidate.aliases()) {
                    if (LexicalText.normalize(alias).equals(normalizedQuery)) {
                        matches = true;
                        break;
                    }
                }
            }
            if (matches) {
                matchedIds.add(candidate.id());
            }
        }
        return matchedIds;
    }
}
