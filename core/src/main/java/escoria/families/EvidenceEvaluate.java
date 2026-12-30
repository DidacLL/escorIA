package escoria.families;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.evidence.OnnxNliJudge;
import escoria.operations.evidence.StructuredPredicateEvaluate;
import escoria.routines.evidence.ExtractAndEvaluateRoutine;
import escoria.routines.evidence.StructuredThenNliRoutine;

/**
 * Evaluates whether supplied {@code sourceText} supports, contradicts, is neutral toward,
 * or leaves unresolved a {@link Claim}.
 *
 * <p>Strategy boundary:
 * <ul>
 *   <li>{@link ExtractAndEvaluateRoutine} ({@code fastest()}/{@code adaptive()}) handles claims
 *       that supply a {@code structuredPredicate} and {@code extractionTarget} by composing
 *       extraction with deterministic {@link StructuredPredicateEvaluate}. For unstructured prose
 *       claims it explicitly returns {@code UNRESOLVED} rather than guessing.</li>
 *   <li>{@link OnnxNliJudge} evaluates unstructured linguistic {@code statement}s using an
 *       owner-configured NLI model.</li>
 *   <li>{@link StructuredThenNliRoutine} ({@code best()} when NLI is configured) runs the
 *       deterministic composed path for structured claims (preserving explicit contradictions and
 *       abstentions) and delegates only unstructured linguistic claims to {@link OnnxNliJudge}.</li>
 * </ul>
 */
public interface EvidenceEvaluate extends Family<EvidenceEvaluate.Input, EvidenceEvaluate.Result> {

    enum Verdict { SUPPORTED, CONTRADICTED, NEUTRAL, UNRESOLVED }

    @Describe("Claim to check: either a structured predicate + extraction target or a prose statement.")
    record Claim(
        @Describe("Natural-language statement (used by NLI when no structured predicate is provided).") String statement,
        @Describe("Optional deterministic predicate to evaluate against an extracted fact.") StructuredPredicateEvaluate.PredicateSpec structuredPredicate,
        @Describe("Optional extraction target locating the fact inside sourceText.") Extract.ExtractionTarget extractionTarget
    ) {}

    @Describe("Source evidence text and the claim to evaluate against it.")
    record Input(
        @Describe("Evidence text to check the claim against.") String sourceText,
        @Describe("Structured or linguistic claim to evaluate.") Claim claim
    ) {}

    /** The optional score describes the selected method's result. It is not a shared confidence scale. */
    @Describe("Evaluation verdict (SUPPORTED, CONTRADICTED, NEUTRAL, UNRESOLVED), optional score, and explanation.")
    record Result(
        @Describe("Verdict: SUPPORTED, CONTRADICTED, NEUTRAL, or UNRESOLVED.") Verdict verdict,
        @Describe("Optional method-specific score (null when unresolved).") Double score,
        @Describe("Human-readable explanation of how the verdict was reached.") String explanation
    ) {}

    static Class<? extends Operation<Input, Result>> fastest() {
        return ExtractAndEvaluateRoutine.class;
    }

    static Class<? extends Operation<Input, Result>> best() {
        return OnnxNliJudge.isConfigured()
            ? StructuredThenNliRoutine.class
            : ExtractAndEvaluateRoutine.class;
    }

    /** Selects the best configured implementation for this Core's application root. */
    static Class<? extends Operation<Input, Result>> best(Core core) {
        return OnnxNliJudge.isConfigured(java.util.Objects.requireNonNull(core, "core").getRoot())
            ? StructuredThenNliRoutine.class : ExtractAndEvaluateRoutine.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return ExtractAndEvaluateRoutine.class;
    }

    /** Preserves structured evaluation and uses NLI for prose only when its resources are available. */
    static Class<? extends Operation<Input, Result>> adaptive(Core core) {
        return OnnxNliJudge.isAdaptiveCandidate(core) ? StructuredThenNliRoutine.class
            : ExtractAndEvaluateRoutine.class;
    }
}
