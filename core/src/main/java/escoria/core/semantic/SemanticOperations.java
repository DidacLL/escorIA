package escoria.core.semantic;

import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.callable.semantic.DenseRetrievalRequest;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.EncodeTextRequest;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.JudgeRequest;
import escoria.callable.semantic.Judgment;
import escoria.callable.semantic.RankedResult;
import escoria.callable.semantic.RetrievalRequest;
import escoria.callable.semantic.RetrievedResult;
import escoria.callable.semantic.Score;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.SparseRetrievalRequest;
import escoria.callable.semantic.SparseText;
import escoria.callable.semantic.TextInput;
import escoria.callable.semantic.TextPair;
import escoria.core.Operations;
import escoria.core.Settings;
import escoria.core.text.QwenLocalGenerator;

import java.util.Objects;
import java.util.function.Consumer;

/** Registrar for all 18 Plan D semantic selection Operations. */
public final class SemanticOperations {
    private SemanticOperations() {}

    public static void register(
            Consumer<Operations.Entry<?, ?>> register,
            RuntimeBindings bindings,
            Settings settings,
            E5Encoder e5,
            QwenLocalGenerator qwen) {
        Objects.requireNonNull(register, "register");
        Objects.requireNonNull(bindings, "bindings");
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(e5, "e5");
        Objects.requireNonNull(qwen, "qwen");

        String e5Unavailable = e5.unavailabilityReason().orElse(null);
        String qwenUnavailable = qwen.unavailabilityReason().orElse(null);
        String lexicalPolicyUnavailable = TextChoices.assessLexicalPolicy(settings).unavailableReason();
        String e5ChoiceUnavailable = TextChoices.combineReasons(
                e5Unavailable,
                TextChoices.assessE5Policy(settings).unavailableReason());

        register.accept(new Operations.Entry<>(
                "compare.exact",
                "Exact text comparison",
                "Compare two strings for exact Unicode equality without normalization.",
                TextPair.class,
                Score.class,
                new TextComparisons.Exact(bindings)));

        register.accept(new Operations.Entry<>(
                "compare.edit",
                "Edit similarity",
                "Compare lexically normalized strings using normalized Unicode code-point Levenshtein similarity.",
                TextPair.class,
                Score.class,
                new TextComparisons.Edit(bindings)));

        register.accept(new Operations.Entry<>(
                "compare.tokens",
                "Token set comparison",
                "Compare distinct normalized lexical token sets using Jaccard similarity.",
                TextPair.class,
                Score.class,
                new TextComparisons.Tokens(bindings)));

        register.accept(new Operations.Entry<>(
                "compare.e5",
                "E5 text comparison",
                "Compare two nonblank texts (at most 512 E5 tokens) via symmetric E5 QUERY/QUERY cosine similarity.",
                TextPair.class,
                Score.class,
                new TextComparisons.E5(bindings, e5),
                e5Unavailable));

        register.accept(new Operations.Entry<>(
                "represent.lexical",
                "Lexical representation",
                "Represent text as sorted distinct normalized lexical tokens.",
                TextInput.class,
                SparseText.class,
                new TextRepresentations.Lexical(bindings)));

        register.accept(new Operations.Entry<>(
                "represent.e5",
                "E5 text encoding",
                "Encode nonblank text (at most 512 E5 tokens) with an E5 role into a 384-dimensional unit vector.",
                EncodeTextRequest.class,
                DenseText.class,
                new TextRepresentations.E5(bindings, e5),
                e5Unavailable));

        register.accept(new Operations.Entry<>(
                "retrieve.lexical",
                "Lexical retrieval",
                "Retrieve up to limit candidates ordered stably by lexical relevance Jaccard score.",
                RetrievalRequest.class,
                RetrievedResult.class,
                new TextRetrievalAndRanking.RetrieveLexical(bindings)));

        register.accept(new Operations.Entry<>(
                "retrieve.e5",
                "E5 retrieval",
                "Retrieve up to limit candidates (at most 512 E5 tokens each) ordered stably by E5 query/passage cosine similarity.",
                RetrievalRequest.class,
                RetrievedResult.class,
                new TextRetrievalAndRanking.RetrieveE5(bindings, e5),
                e5Unavailable));

        register.accept(new Operations.Entry<>(
                "rank.lexical",
                "Lexical ranking",
                "Rank all candidates stably in descending order by lexical relevance Jaccard score.",
                SelectionRequest.class,
                RankedResult.class,
                new TextRetrievalAndRanking.RankLexical(bindings)));

        register.accept(new Operations.Entry<>(
                "rank.e5",
                "E5 ranking",
                "Rank all candidates (at most 512 E5 tokens each) stably in descending order by E5 query/passage cosine similarity.",
                SelectionRequest.class,
                RankedResult.class,
                new TextRetrievalAndRanking.RankE5(bindings, e5),
                e5Unavailable));

        register.accept(new Operations.Entry<>(
                "retrieve.prepared.lexical",
                "Prepared lexical retrieval",
                "Retrieve up to limit pre-tokenized SparseText candidates ordered stably by lexical relevance Jaccard score.",
                SparseRetrievalRequest.class,
                RetrievedResult.class,
                new TextRetrievalAndRanking.RetrievePreparedLexical(bindings)));

        register.accept(new Operations.Entry<>(
                "retrieve.prepared.e5",
                "Prepared E5 retrieval",
                "Retrieve up to limit pre-encoded DenseText candidates offline by E5 query/passage dot product without loading E5.",
                DenseRetrievalRequest.class,
                RetrievedResult.class,
                new TextRetrievalAndRanking.RetrievePreparedE5(bindings)));

        register.accept(new Operations.Entry<>(
                "choose.alias",
                "Alias choice",
                "Choose the sole candidate matching the normalized query by exact text or alias.",
                SelectionRequest.class,
                ChoiceResult.class,
                new TextChoices.Alias(bindings)));

        register.accept(new Operations.Entry<>(
                "choose.ranked.lexical",
                "Ranked lexical choice",
                "Choose by exact normalized alias first, otherwise by rank.lexical and configured minimum/lead policy.",
                SelectionRequest.class,
                ChoiceResult.class,
                new TextChoices.RankedLexical(bindings, settings),
                lexicalPolicyUnavailable));

        register.accept(new Operations.Entry<>(
                "choose.ranked.e5",
                "Ranked E5 choice",
                "Choose by exact normalized alias first, otherwise by rank.e5 and configured E5 minimum/lead policy.",
                SelectionRequest.class,
                ChoiceResult.class,
                new TextChoices.RankedE5(bindings, settings, e5),
                e5ChoiceUnavailable));

        register.accept(new Operations.Entry<>(
                "choose.criterion.qwen",
                "Criterion choice (Qwen)",
                "Choose one candidate satisfying a natural-language criterion via local Qwen JSON selection.",
                CriterionChoiceRequest.class,
                ChoiceResult.class,
                new TextChoices.CriterionQwen(bindings, settings, qwen),
                qwenUnavailable));

        register.accept(new Operations.Entry<>(
                "judge.text-condition",
                "Text condition judgment",
                "Judge whether evidence satisfies a literal containment, regex containment, or full-string regex condition.",
                JudgeRequest.class,
                Judgment.class,
                new TextJudgments.TextCondition(bindings)));

        register.accept(new Operations.Entry<>(
                "judge.support.qwen",
                "Evidence support judgment (Qwen)",
                "Judge whether supplied evidence supports, contradicts, or leaves undetermined a prose claim via local Qwen.",
                EvidenceClaim.class,
                EvidenceVerdict.class,
                new TextJudgments.SupportQwen(bindings, settings, qwen),
                qwenUnavailable));
    }
}
