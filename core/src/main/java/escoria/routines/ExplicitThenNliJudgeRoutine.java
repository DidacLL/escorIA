package escoria.routines;

import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.EvidenceJudge;
import escoria.operations.evidence.ExplicitEvidenceJudge;
import escoria.operations.evidence.OnnxNliJudge;

import java.util.function.Consumer;

/** Resolves explicit facts in Java before using a configured NLI model for non-structured claims. */
public class ExplicitThenNliJudgeRoutine extends Routine<EvidenceJudge.Input, EvidenceJudge.Result>
    implements EvidenceJudge {

    public ExplicitThenNliJudgeRoutine(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        Result explicit = core.run(ExplicitEvidenceJudge.class, input).await();
        // Keep a deliberate abstention on an explicit comparison, such as conflicting values.
        if (explicit.verdict() != Verdict.UNRESOLVED || ExplicitEvidenceJudge.handlesComparison(input.hypothesis())
            || !OnnxNliJudge.isConfigured()) {
            return explicit;
        }
        return core.run(OnnxNliJudge.class, input).await();
    }
}
