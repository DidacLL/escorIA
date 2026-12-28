package escoria.routines.evidence;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.EvidenceEvaluate;
import escoria.operations.evidence.OnnxNliJudge;
import escoria.operations.evidence.StructuredPredicateEvaluate;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Evaluates structured claims deterministically via {@link ExtractAndEvaluateRoutine} without
 * ever overriding explicit {@code CONTRADICTED} or {@code UNRESOLVED} outcomes, and delegates
 * unstructured linguistic claims (no structured predicate or blank {@code factKey}) to
 * {@link OnnxNliJudge}.
 */
@Describe(title = "Structured + NLI Judge", category = "Search, Extract & Verify", value = "Checks structured rules deterministically when provided, and falls back to the AI model for free-text statements.")
public class StructuredThenNliRoutine extends Routine<EvidenceEvaluate.Input, EvidenceEvaluate.Result>
    implements EvidenceEvaluate, AutoCloseable {

    private final OnnxNliJudge nliJudge;
    private final boolean createdInternally;

    public StructuredThenNliRoutine(Core core) {
        super(core);
        this.nliJudge = new OnnxNliJudge(core);
        this.createdInternally = true;
    }

    public StructuredThenNliRoutine(Core core, OnnxNliJudge nliJudge) {
        super(core);
        this.nliJudge = Objects.requireNonNull(nliJudge, "nliJudge");
        this.createdInternally = false;
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input");
        if (input.sourceText() == null || input.sourceText().isBlank() || input.claim() == null) {
            return new Result(Verdict.UNRESOLVED, null, "Source text and claim are required.");
        }

        // Route claims with a structured predicate exclusively to deterministic extraction+evaluation;
        // only unstructured linguistic claims fall through to the ONNX NLI model.
        StructuredPredicateEvaluate.PredicateSpec predicate = input.claim().structuredPredicate();
        if (predicate != null && predicate.factKey() != null && !predicate.factKey().isBlank()) {
            return core.run(ExtractAndEvaluateRoutine.class, input).await();
        }
        return core.run(nliJudge, input).await();
    }

    @Override
    public void close() {
        if (createdInternally) {
            nliJudge.close();
        }
    }
}
