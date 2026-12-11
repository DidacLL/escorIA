package escoria.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.files.TextEdits;
import escoria.callable.files.TextVersions;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseText;
import escoria.callable.semantic.JudgeRequest;
import escoria.callable.semantic.Judgment;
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
import escoria.callable.semantic.TextCriterionMode;
import escoria.callable.semantic.TextInput;
import escoria.callable.semantic.TextPair;
import escoria.callable.semantic.TextRange;
import escoria.core.files.MyersLineEdits;
import escoria.core.semantic.LexicalTokens;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

final class LexicalOperations {
    private static final String RANK_ID = "rank.lexical";
    private static final String RELEVANCE = "lexical-relevance-jaccard";
    private static final Comparator<ScoredId> DESCENDING_RELEVANCE =
            Comparator.comparingDouble((ScoredId item) -> item.score().value()).reversed();

    private LexicalOperations() {}

    static void register(Operations operations, RuntimeBindings bindings, Settings settings) {
        operations.register(bindings, "compare.exact", "Compare exact text", "Compare Unicode text without normalization.",
                TextPair.class, Score.class,
                input -> new Score("unicode-exact", input.left().equals(input.right()) ? 1 : 0));
        operations.register(bindings, "compare.edit", "Compare by edit distance", "Compare normalized Unicode code points.",
                TextPair.class, Score.class, LexicalOperations::editScore);
        operations.register(bindings, "compare.tokens", "Compare token sets", "Compare normalized distinct tokens.",
                TextPair.class, Score.class,
                input -> new Score("lexical-set-jaccard", LexicalTokens.jaccard(terms(input.left()), terms(input.right()))));
        operations.register(bindings, "represent.lexical", "Represent lexical terms", "Return sorted distinct normalized tokens.",
                TextInput.class, SparseText.class,
                input -> new SparseText(terms(input.text()).stream().sorted().toList()));
        operations.register(new Operations.Entry<>(RANK_ID, "Rank by lexical relevance", "Order candidates by token overlap.",
                SelectionRequest.class, RankedResult.class, new LexicalRank(bindings)));
        operations.register(new Operations.Entry<>("retrieve.lexical", "Retrieve by lexical relevance",
                "Retrieve a bounded list of candidates by token overlap.",
                RetrievalRequest.class, RetrievedResult.class, new LexicalRetrieve(bindings)));
        operations.register(bindings, "retrieve.prepared.lexical", "Retrieve prepared lexical text",
                "Score existing token sets by lexical relevance.",
                SparseRetrievalRequest.class, RetrievedResult.class, LexicalOperations::retrievePrepared);
        operations.register(new Operations.Entry<>("choose.alias", "Choose by name or alias",
                "Resolve a unique exact normalized text or alias.",
                SelectionRequest.class, ChoiceResult.class, new AliasChoice(bindings)));
        registerRankedChoice(operations, bindings, settings, "choose.ranked.lexical", RANK_ID, 0, true, null);
        operations.register(bindings, "judge.text-condition", "Judge a text condition",
                "Evaluate a literal or regex condition and return the original match range.",
                JudgeRequest.class, Judgment.class, LexicalOperations::judge);
        operations.register(new Operations.Entry<>("text.line-edits.myers", "Identify line edits",
                "Identify minimal edits between two ordered versions using Myers diff.",
                TextVersions.class, TextEdits.class, new MyersLineEdits(bindings)));
    }

    static void registerRankedChoice(Operations operations, RuntimeBindings bindings, Settings settings,
                                     String id, String rankId, double minimumAllowed, boolean minimumExclusive,
                                     String unavailableReason) {
        var defaults = JsonNodeFactory.instance.nullNode();
        settings.register(id, id + ".json", defaults, true,
                saved -> assessChoicePolicy(saved, minimumAllowed, minimumExclusive));
        JsonNode policy = settings.effective(id);
        if (unavailableReason == null && !policy.isObject()) {
            unavailableReason = "Configure a valid minimum and lead for " + id + " and restart the core.";
        }
        operations.register(new Operations.Entry<>(id, id.equals("choose.ranked.lexical")
                ? "Choose by lexical rank" : "Choose by semantic rank",
                "Resolve a unique alias or apply the configured minimum and lead to " + rankId + ".",
                SelectionRequest.class, ChoiceResult.class,
                new RankedChoice(bindings, rankId, policy.path("minimum").asDouble(), policy.path("lead").asDouble()),
                unavailableReason));
    }

    private static Settings.Assessment assessChoicePolicy(JsonNode saved, double minimumAllowed, boolean minimumExclusive) {
        var absent = JsonNodeFactory.instance.nullNode();
        if (saved.isNull() || saved.isObject() && saved.isEmpty()) return new Settings.Assessment(absent, List.of());
        JsonNode minimum = saved.path("minimum");
        JsonNode lead = saved.path("lead");
        var problems = new ArrayList<String>(2);
        double value = minimum.asDouble();
        if (!minimum.isNumber() || !Double.isFinite(value) || value < minimumAllowed || value > 1
                || minimumExclusive && value == minimumAllowed) {
            problems.add("Minimum must be in " + (minimumExclusive ? "(" : "[") + minimumAllowed + ", 1]");
        }
        double margin = lead.asDouble();
        if (!lead.isNumber() || !Double.isFinite(margin) || margin <= 0 || margin > 1 - minimumAllowed) {
            problems.add("Lead must be in (0, " + (1 - minimumAllowed) + "]");
        }
        return new Settings.Assessment(problems.isEmpty() ? saved : absent, problems);
    }

    private static Score editScore(TextPair pair) {
        String left = LexicalTokens.normalize(pair.left());
        String right = LexicalTokens.normalize(pair.right());
        int leftLength = left.codePointCount(0, left.length());
        int rightLength = right.codePointCount(0, right.length());
        int longest = Math.max(leftLength, rightLength);
        if (longest == 0) return new Score("normalized-codepoint-edit", 1);

        String longer = leftLength >= rightLength ? left : right;
        int[] columns = (leftLength >= rightLength ? right : left).codePoints().toArray();
        int[] previous = new int[columns.length + 1];
        int[] current = new int[previous.length];
        for (int i = 0; i < previous.length; i++) previous[i] = i;

        int row = 0;
        for (int offset = 0; offset < longer.length();) {
            int codePoint = longer.codePointAt(offset);
            current[0] = ++row;
            for (int column = 1; column < previous.length; column++) {
                int substitute = previous[column - 1] + (codePoint == columns[column - 1] ? 0 : 1);
                int insertOrDelete = Math.min(previous[column], current[column - 1]) + 1;
                current[column] = Math.min(substitute, insertOrDelete);
            }
            int[] reused = previous;
            previous = current;
            current = reused;
            offset += Character.charCount(codePoint);
        }
        return new Score("normalized-codepoint-edit", 1 - previous[columns.length] / (double) longest);
    }

    private static Set<String> terms(String text) {
        return new HashSet<>(LexicalTokens.tokens(text));
    }

    private static Set<String> preparedTerms(SparseText text) {
        String previous = null;
        for (String term : text.terms()) {
            if (!LexicalTokens.isNormalizedToken(term) || previous != null && previous.compareTo(term) >= 0) {
                throw new IllegalArgumentException("Sparse text requires sorted, distinct normalized tokens: " + term);
            }
            previous = term;
        }
        return new HashSet<>(text.terms());
    }

    private static ScoredId score(String id, Set<String> query, Set<String> candidate) {
        double value = query.isEmpty() || candidate.isEmpty() ? 0 : LexicalTokens.jaccard(query, candidate);
        return new ScoredId(id, new Score(RELEVANCE, value));
    }

    private static List<ScoredId> rank(String query, List<TextCandidate> candidates) {
        LexicalTokens.validateCandidates(query, candidates);
        var queryTerms = terms(query);
        return candidates.stream().map(candidate -> score(candidate.id(), queryTerms, terms(candidate.text())))
                .sorted(DESCENDING_RELEVANCE).toList();
    }

    private static RetrievedResult retrievePrepared(SparseRetrievalRequest input) {
        requireLimit(input.limit());
        var query = preparedTerms(input.query());
        LexicalTokens.validateIds(input.collection().stream().map(candidate -> candidate.id()).toList());
        // Build every score before applying the limit so invalid retained rows cannot be hidden by zero.
        var scores = new ArrayList<ScoredId>(input.collection().size());
        for (var candidate : input.collection()) {
            scores.add(score(candidate.id(), query, preparedTerms(candidate.representation())));
        }
        scores.sort(DESCENDING_RELEVANCE);
        return new RetrievedResult(scores.subList(0, Math.min(scores.size(), input.limit())));
    }

    private static void requireLimit(int limit) {
        if (limit < 0) throw new IllegalArgumentException("Retrieval limit must be nonnegative");
    }

    private static Judgment judge(JudgeRequest input) {
        var criterion = input.criterion();
        String expression = criterion.expression();
        if (criterion.mode() == TextCriterionMode.CONTAINS_LITERAL) {
            if (expression.isEmpty()) throw new IllegalArgumentException("A literal condition cannot be empty");
            expression = Pattern.quote(expression);
        }
        int flags = criterion.ignoreCase() ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0;
        var matcher = Pattern.compile(expression, flags).matcher(input.evidence());
        boolean matches = criterion.mode() == TextCriterionMode.MATCHES_REGEX ? matcher.matches() : matcher.find();
        return new Judgment(matches, matches ? Optional.of(new TextRange(matcher.start(), matcher.end())) : Optional.empty());
    }

    private static final class LexicalRank extends Operation<SelectionRequest, RankedResult> implements RankText {
        LexicalRank(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected RankedResult execute(SelectionRequest input) {
            return new RankedResult(rank(input.query(), input.candidates()));
        }
    }

    private static final class LexicalRetrieve extends Operation<RetrievalRequest, RetrievedResult> implements RetrieveText {
        LexicalRetrieve(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected RetrievedResult execute(RetrievalRequest input) {
            requireLimit(input.limit());
            var scores = rank(input.query(), input.collection());
            return new RetrievedResult(scores.subList(0, Math.min(input.limit(), scores.size())));
        }
    }

    private static final class AliasChoice extends Operation<SelectionRequest, ChoiceResult> implements ChooseText {
        AliasChoice(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected ChoiceResult execute(SelectionRequest input) {
            var matches = LexicalTokens.aliasMatches(input);
            return new ChoiceResult(matches.size() == 1 ? Optional.of(matches.getFirst()) : Optional.empty());
        }
    }

    private static final class RankedChoice extends Operation<SelectionRequest, ChoiceResult> implements ChooseText {
        private final String rankId;
        private final double minimum;
        private final double lead;

        RankedChoice(RuntimeBindings bindings, String rankId, double minimum, double lead) {
            super(bindings);
            this.rankId = rankId;
            this.minimum = minimum;
            this.lead = lead;
        }

        @Override
        protected ChoiceResult execute(SelectionRequest input) throws Exception {
            var exact = LexicalTokens.aliasMatches(input);
            if (exact.size() == 1) return new ChoiceResult(Optional.of(exact.getFirst()));
            if (!exact.isEmpty() || input.candidates().isEmpty()) return new ChoiceResult(Optional.empty());

            var ranked = operations().require(rankId, RankText.class).call(input).items();
            var top = ranked.getFirst();
            boolean meetsMinimum = top.score().value() >= minimum;
            boolean leads = ranked.size() == 1 || top.score().value() - ranked.get(1).score().value() >= lead;
            return new ChoiceResult(meetsMinimum && leads ? Optional.of(top.id()) : Optional.empty());
        }
    }
}
