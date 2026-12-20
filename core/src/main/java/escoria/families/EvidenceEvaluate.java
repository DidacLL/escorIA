package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.evidence.OnnxNliJudge;
import escoria.operations.evidence.StructuredPredicateEvaluate;
import escoria.routines.ExtractAndEvaluateRoutine;
import escoria.routines.StructuredThenNliRoutine;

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

    record Claim(
        String statement,
        StructuredPredicateEvaluate.PredicateSpec structuredPredicate,
        Extract.ExtractionTarget extractionTarget
    ) {}

    record Input(String sourceText, Claim claim) {}

    /** The optional score describes the selected method's result. It is not a shared confidence scale. */
    record Result(Verdict verdict, Double score, String explanation) {}

    static Class<? extends Operation<Input, Result>> fastest() {
        return ExtractAndEvaluateRoutine.class;
    }

    static Class<? extends Operation<Input, Result>> best() {
        return OnnxNliJudge.isConfigured()
            ? StructuredThenNliRoutine.class
            : ExtractAndEvaluateRoutine.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return ExtractAndEvaluateRoutine.class;
    }
}
