package escoria.core.semantic;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseText;
import escoria.callable.semantic.DenseRetrievalRequest;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.E5Role;
import escoria.callable.semantic.JudgeRequest;
import escoria.callable.semantic.Judgment;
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
import escoria.callable.semantic.TextInput;
import escoria.callable.semantic.TextPair;
import escoria.callable.semantic.TextRange;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.function.ToDoubleBiFunction;
import java.util.regex.Pattern;

import static escoria.callable.semantic.TextCriterionMode.CONTAINS_LITERAL;
import static escoria.callable.semantic.TextCriterionMode.MATCHES_REGEX;

public final class SemanticOperations {
    static final String LEXICAL_RELEVANCE = "lexical-relevance-jaccard";
    static final String E5_RELEVANCE = "e5-qp-cosine";
    static final ChoiceResult NO_CHOICE = new ChoiceResult(Optional.empty());

    private SemanticOperations() {}

    static void validateAlternatives(String query, List<TextCandidate> candidates) {
        if (query.isBlank()) throw new IllegalArgumentException("Expected nonblank query or criterion");
        var ids = new HashSet<String>();
        for (TextCandidate candidate : candidates) {
            validateId(ids, candidate.id());
            if (candidate.text().isBlank() || candidate.aliases().stream().anyMatch(String::isBlank)) {
                throw new IllegalArgumentException("Expected nonblank description and aliases for " + candidate.id());
            }
        }
    }

    static void validateId(HashSet<String> ids, String id) {
        if (id.isBlank() || !ids.add(id)) {
            throw new IllegalArgumentException("Blank or repeated candidate ID: " + id);
        }
    }

    static void validateLimit(int limit) {
        if (limit < 0) throw new IllegalArgumentException("Expected a nonnegative retrieval limit");
    }

    static ScoredId item(String id, String measure, double value) {
        return new ScoredId(id, new Score(measure, value == 0 ? 0 : value));
    }

    static List<ScoredId> highest(List<ScoredId> scores, int limit) {
        scores.sort(Comparator.comparingDouble((ScoredId item) -> item.score().value()).reversed());
        return scores.subList(0, Math.min(limit, scores.size()));
    }

    static ChoiceResult choice(String id) {
        return new ChoiceResult(Optional.of(id));
    }

    private static List<ScoredId> lexical(String query, List<TextCandidate> candidates, int limit) {
        validateLimit(limit);
        validateAlternatives(query, candidates);
        if (limit == 0) return List.of();

        List<String> terms = LexicalText.terms(query);
        var scores = new ArrayList<ScoredId>(candidates.size());
        for (TextCandidate candidate : candidates) {
            double score = LexicalText.relevance(terms, LexicalText.terms(candidate.text()));
            scores.add(item(candidate.id(), LEXICAL_RELEVANCE, score));
        }
        return highest(scores, limit);
    }

    private static List<String> aliasMatches(SelectionRequest input) {
        validateAlternatives(input.query(), input.candidates());
        String query = LexicalText.normalize(input.query());
        return input.candidates().stream()
                .filter(candidate -> LexicalText.normalize(candidate.text()).equals(query)
                        || candidate.aliases().stream().anyMatch(alias -> LexicalText.normalize(alias).equals(query)))
                .map(TextCandidate::id)
                .toList();
    }

    static float[] vector(DenseText value, E5Role expected) {
        if (value.role() != expected) throw new IllegalArgumentException("Expected an E5 " + expected + " vector");
        return value.values();
    }

    public static double cosine(float[] left, float[] right) {
        if (left.length != right.length) {
            throw new IllegalArgumentException("Incompatible E5 dimensions: " + left.length + " and " + right.length);
        }
        double score = 0;
        for (int i = 0; i < left.length; i++) score += (double) left[i] * right[i];
        return score;
    }

    public static final class Compare extends Operation<TextPair, Score> {
        private final String measure;
        private final ToDoubleBiFunction<String, String> comparison;

        private Compare(RuntimeBindings bindings, String measure, ToDoubleBiFunction<String, String> comparison) {
            super(bindings);
            this.measure = measure;
            this.comparison = comparison;
        }

        public static Compare exact(RuntimeBindings bindings) {
            return new Compare(bindings, "unicode-exact", (left, right) -> left.equals(right) ? 1 : 0);
        }

        public static Compare edit(RuntimeBindings bindings) {
            return new Compare(bindings, "normalized-codepoint-edit", LexicalText::editSimilarity);
        }

        public static Compare tokens(RuntimeBindings bindings) {
            return new Compare(bindings, "lexical-set-jaccard",
                    (left, right) -> LexicalText.jaccard(LexicalText.terms(left), LexicalText.terms(right)));
        }

        @Override protected Score execute(TextPair input) {
            return new Score(measure, comparison.applyAsDouble(input.left(), input.right()));
        }
    }

    public static final class RepresentLexical extends Operation<TextInput, SparseText> {
        public RepresentLexical(RuntimeBindings bindings) { super(bindings); }
        @Override protected SparseText execute(TextInput input) {
            return new SparseText(LexicalText.terms(input.text()));
        }
    }

    public static final class RankLexical extends Operation<SelectionRequest, RankedResult> implements RankText {
        public RankLexical(RuntimeBindings bindings) { super(bindings); }
        @Override protected RankedResult execute(SelectionRequest input) {
            return new RankedResult(lexical(input.query(), input.candidates(), input.candidates().size()));
        }
    }

    public static final class RetrieveLexical extends Operation<RetrievalRequest, RetrievedResult> implements RetrieveText {
        public RetrieveLexical(RuntimeBindings bindings) { super(bindings); }
        @Override protected RetrievedResult execute(RetrievalRequest input) {
            return new RetrievedResult(lexical(input.query(), input.collection(), input.limit()));
        }
    }

    public static final class RetrieveSparse extends Operation<SparseRetrievalRequest, RetrievedResult> {
        public RetrieveSparse(RuntimeBindings bindings) { super(bindings); }
        @Override protected RetrievedResult execute(SparseRetrievalRequest input) {
            validateLimit(input.limit());
            List<String> query = input.query().terms();
            LexicalText.validateTerms(query);
            var ids = new HashSet<String>();
            var scores = new ArrayList<ScoredId>(input.collection().size());
            for (PreparedCandidate<SparseText> candidate : input.collection()) {
                validateId(ids, candidate.id());
                List<String> terms = candidate.representation().terms();
                LexicalText.validateTerms(terms);
                scores.add(item(candidate.id(), LEXICAL_RELEVANCE, LexicalText.relevance(query, terms)));
            }
            return new RetrievedResult(highest(scores, input.limit()));
        }
    }

    public static final class RetrieveDense extends Operation<DenseRetrievalRequest, RetrievedResult> {
        public RetrieveDense(RuntimeBindings bindings) { super(bindings); }
        @Override protected RetrievedResult execute(DenseRetrievalRequest input) {
            validateLimit(input.limit());
            float[] query = vector(input.query(), E5Role.QUERY);
            var ids = new HashSet<String>();
            var scores = new ArrayList<ScoredId>(input.collection().size());
            for (PreparedCandidate<DenseText> candidate : input.collection()) {
                validateId(ids, candidate.id());
                scores.add(item(candidate.id(), E5_RELEVANCE,
                        cosine(query, vector(candidate.representation(), E5Role.PASSAGE))));
            }
            return new RetrievedResult(highest(scores, input.limit()));
        }
    }

    public static final class ChooseAlias extends Operation<SelectionRequest, ChoiceResult> implements ChooseText {
        public ChooseAlias(RuntimeBindings bindings) { super(bindings); }
        @Override protected ChoiceResult execute(SelectionRequest input) {
            List<String> matches = aliasMatches(input);
            return matches.size() == 1 ? choice(matches.getFirst()) : NO_CHOICE;
        }
    }

    public static final class ChooseRanked extends Operation<SelectionRequest, ChoiceResult> implements ChooseText {
        private final String rankId;
        private final SemanticSettings.RankedPolicy policy;

        public ChooseRanked(RuntimeBindings bindings, String rankId, SemanticSettings.RankedPolicy policy) {
            super(bindings);
            this.rankId = rankId;
            this.policy = policy;
        }

        @Override protected ChoiceResult execute(SelectionRequest input) throws Exception {
            List<String> matches = aliasMatches(input);
            if (matches.size() == 1) return choice(matches.getFirst());
            if (!matches.isEmpty() || input.candidates().isEmpty()) return NO_CHOICE;
            if (policy == null) throw new IllegalStateException("Expected an explicit " + rankId + " choice policy");
            List<ScoredId> ranked = operations().require(rankId, RankText.class).call(input).items();
            ScoredId first = ranked.getFirst();
            double value = first.score().value();
            if (value < policy.minimum()
                    || (ranked.size() > 1 && value - ranked.get(1).score().value() < policy.margin())) {
                return NO_CHOICE;
            }
            return choice(first.id());
        }
    }

    public static final class JudgeText extends Operation<JudgeRequest, Judgment> {
        public JudgeText(RuntimeBindings bindings) { super(bindings); }
        @Override protected Judgment execute(JudgeRequest input) {
            var criterion = input.criterion();
            String expression = criterion.expression();
            if (criterion.mode() == CONTAINS_LITERAL) {
                if (expression.isEmpty()) throw new IllegalArgumentException("Literal text must not be empty");
                expression = Pattern.quote(expression);
            }
            int flags = criterion.ignoreCase() ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0;
            var matcher = Pattern.compile(expression, flags).matcher(input.evidence());
            boolean satisfied = criterion.mode() == MATCHES_REGEX ? matcher.matches() : matcher.find();
            return new Judgment(satisfied, satisfied
                    ? Optional.of(new TextRange(matcher.start(), matcher.end())) : Optional.empty());
        }
    }
}
