package escoria.core.semantic;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.DenseRetrievalRequest;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.E5Role;
import escoria.callable.semantic.PreparedCandidate;
import escoria.callable.semantic.RankText;
import escoria.callable.semantic.RankedResult;
import escoria.callable.semantic.RetrievalRequest;
import escoria.callable.semantic.RetrieveText;
import escoria.callable.semantic.RetrievedResult;
import escoria.callable.semantic.Score;
import escoria.callable.semantic.ScoredId;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.SparseRetrievalRequest;
import escoria.callable.semantic.SparseText;
import escoria.callable.semantic.TextCandidate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Raw and prepared ranking and retrieval Operations (rank.*, retrieve.*, retrieve.prepared.*). */
final class TextRetrievalAndRanking {
    private static final String MEASURE_LEXICAL_RELEVANCE = "lexical-relevance-jaccard";
    private static final String MEASURE_E5_QP_COSINE = "e5-qp-cosine";

    private TextRetrievalAndRanking() {}

    static final class RankLexical extends Operation<SelectionRequest, RankedResult> implements RankText {
        RankLexical(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected RankedResult execute(SelectionRequest input) {
            Objects.requireNonNull(input, "input");
            SemanticValidation.requireNonBlank(input.query(), "query");
            SemanticValidation.validateCandidates(input.candidates());
            if (input.candidates().isEmpty()) {
                return new RankedResult(List.of());
            }
            return new RankedResult(scoreAndSortLexical(input.query(), input.candidates()));
        }
    }

    static final class RetrieveLexical extends Operation<RetrievalRequest, RetrievedResult> implements RetrieveText {
        RetrieveLexical(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected RetrievedResult execute(RetrievalRequest input) {
            Objects.requireNonNull(input, "input");
            SemanticValidation.requireNonBlank(input.query(), "query");
            SemanticValidation.validateNonNegativeLimit(input.limit());
            SemanticValidation.validateCandidates(input.collection());
            if (input.limit() == 0 || input.collection().isEmpty()) {
                return new RetrievedResult(List.of());
            }
            List<ScoredId> sorted = scoreAndSortLexical(input.query(), input.collection());
            return new RetrievedResult(topHits(sorted, input.limit()));
        }
    }

    static final class RankE5 extends Operation<SelectionRequest, RankedResult> implements RankText {
        private final E5Encoder e5;

        RankE5(RuntimeBindings bindings, E5Encoder e5) {
            super(bindings);
            this.e5 = Objects.requireNonNull(e5, "e5");
        }

        @Override
        protected RankedResult execute(SelectionRequest input) {
            Objects.requireNonNull(input, "input");
            SemanticValidation.requireNonBlank(input.query(), "query");
            SemanticValidation.validateCandidates(input.candidates());
            float[] queryVec = e5.encode(input.query(), E5Role.QUERY);
            if (input.candidates().isEmpty()) {
                return new RankedResult(List.of());
            }
            return new RankedResult(scoreAndSortE5(e5, queryVec, input.candidates()));
        }
    }

    static final class RetrieveE5 extends Operation<RetrievalRequest, RetrievedResult> implements RetrieveText {
        private final E5Encoder e5;

        RetrieveE5(RuntimeBindings bindings, E5Encoder e5) {
            super(bindings);
            this.e5 = Objects.requireNonNull(e5, "e5");
        }

        @Override
        protected RetrievedResult execute(RetrievalRequest input) {
            Objects.requireNonNull(input, "input");
            SemanticValidation.requireNonBlank(input.query(), "query");
            SemanticValidation.validateNonNegativeLimit(input.limit());
            SemanticValidation.validateCandidates(input.collection());
            float[] queryVec = e5.encode(input.query(), E5Role.QUERY);
            if (input.limit() == 0 || input.collection().isEmpty()) {
                return new RetrievedResult(List.of());
            }
            List<ScoredId> sorted = scoreAndSortE5(e5, queryVec, input.collection());
            return new RetrievedResult(topHits(sorted, input.limit()));
        }
    }

    static final class RetrievePreparedLexical extends Operation<SparseRetrievalRequest, RetrievedResult> {
        RetrievePreparedLexical(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected RetrievedResult execute(SparseRetrievalRequest input) {
            Objects.requireNonNull(input, "input");
            SemanticValidation.validateNonNegativeLimit(input.limit());
            SemanticValidation.validateSparseText(input.query(), "query");
            Set<String> seenIds = new HashSet<>();
            for (PreparedCandidate<SparseText> candidate : input.collection()) {
                Objects.requireNonNull(candidate, "candidate");
                String id = SemanticValidation.requireNonBlank(candidate.id(), "candidate id");
                if (!seenIds.add(id)) {
                    throw new IllegalArgumentException("Duplicate candidate id: " + id);
                }
                SemanticValidation.validateSparseText(
                        candidate.representation(), "representation for candidate '" + id + "'");
            }
            if (input.limit() == 0 || input.collection().isEmpty()) {
                return new RetrievedResult(List.of());
            }
            List<String> queryTerms = input.query().terms();
            var scored = new ArrayList<ScoredId>(input.collection().size());
            for (PreparedCandidate<SparseText> candidate : input.collection()) {
                double score = SemanticValidation.jaccardRelevanceSortedLists(
                        queryTerms, candidate.representation().terms());
                scored.add(new ScoredId(candidate.id(), new Score(MEASURE_LEXICAL_RELEVANCE, score)));
            }
            List<ScoredId> sorted = SemanticValidation.rankDescendingStable(scored);
            return new RetrievedResult(topHits(sorted, input.limit()));
        }
    }

    /** Offline dot-product retrieval over pre-encoded DenseText vectors; never touches E5Encoder. */
    static final class RetrievePreparedE5 extends Operation<DenseRetrievalRequest, RetrievedResult> {
        RetrievePreparedE5(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected RetrievedResult execute(DenseRetrievalRequest input) {
            Objects.requireNonNull(input, "input");
            SemanticValidation.validateNonNegativeLimit(input.limit());
            if (input.query().role() != E5Role.QUERY) {
                throw new IllegalArgumentException(
                        "Expected QUERY role for query DenseText, got: " + input.query().role());
            }
            Set<String> seenIds = new HashSet<>();
            for (PreparedCandidate<DenseText> candidate : input.collection()) {
                Objects.requireNonNull(candidate, "candidate");
                String id = SemanticValidation.requireNonBlank(candidate.id(), "candidate id");
                if (!seenIds.add(id)) {
                    throw new IllegalArgumentException("Duplicate candidate id: " + id);
                }
                if (candidate.representation().role() != E5Role.PASSAGE) {
                    throw new IllegalArgumentException(
                            "Expected PASSAGE role for candidate '" + id + "', got: "
                                    + candidate.representation().role());
                }
            }
            if (input.limit() == 0 || input.collection().isEmpty()) {
                return new RetrievedResult(List.of());
            }
            float[] queryVec = input.query().values();
            var scored = new ArrayList<ScoredId>(input.collection().size());
            for (PreparedCandidate<DenseText> candidate : input.collection()) {
                double score = SemanticValidation.dotProduct(queryVec, candidate.representation().values());
                scored.add(new ScoredId(candidate.id(), new Score(MEASURE_E5_QP_COSINE, score)));
            }
            List<ScoredId> sorted = SemanticValidation.rankDescendingStable(scored);
            return new RetrievedResult(topHits(sorted, input.limit()));
        }
    }

    private static List<ScoredId> scoreAndSortLexical(String query, List<TextCandidate> candidates) {
        Set<String> queryTokens = LexicalText.distinctTokens(query);
        var scored = new ArrayList<ScoredId>(candidates.size());
        for (TextCandidate candidate : candidates) {
            Set<String> candidateTokens = LexicalText.distinctTokens(candidate.text());
            double score = SemanticValidation.jaccardRelevance(queryTokens, candidateTokens);
            scored.add(new ScoredId(candidate.id(), new Score(MEASURE_LEXICAL_RELEVANCE, score)));
        }
        return SemanticValidation.rankDescendingStable(scored);
    }

    private static List<ScoredId> scoreAndSortE5(E5Encoder e5, float[] queryVec, List<TextCandidate> candidates) {
        var scored = new ArrayList<ScoredId>(candidates.size());
        for (TextCandidate candidate : candidates) {
            float[] passageVec = e5.encode(candidate.text(), E5Role.PASSAGE);
            double score = SemanticValidation.dotProduct(queryVec, passageVec);
            scored.add(new ScoredId(candidate.id(), new Score(MEASURE_E5_QP_COSINE, score)));
        }
        return SemanticValidation.rankDescendingStable(scored);
    }

    private static List<ScoredId> topHits(List<ScoredId> sorted, int limit) {
        return List.copyOf(sorted.subList(0, Math.min(limit, sorted.size())));
    }
}
