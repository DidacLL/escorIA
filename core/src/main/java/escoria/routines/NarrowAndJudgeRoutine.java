package escoria.routines;

import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.EvidenceJudge;
import escoria.families.TextRank;
import escoria.operations.OnnxNliJudge;

import java.util.List;
import java.util.function.Consumer;

/** Retrieves one relevant passage and uses an explicitly configured NLI model to assess it. */
public class NarrowAndJudgeRoutine extends Routine<NarrowAndJudgeRoutine.Input, NarrowAndJudgeRoutine.Result> {

    public record Input(String claim, List<String> passages) {}

    public record Result(String selectedPassage, double retrievalScore, EvidenceJudge.Result judgment) {}

    public NarrowAndJudgeRoutine(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        TextRank.Result ranked = core.run(
            TextRank.fastest(), new TextRank.Input(input.claim(), input.passages(), 1)
        ).await();

        if (ranked.matches().isEmpty() || ranked.matches().getFirst().score() <= 0.0) {
            return new Result("", 0.0, new EvidenceJudge.Result(
                EvidenceJudge.Verdict.UNRESOLVED, null, "No passage matched the lexical query."
            ));
        }

        TextRank.Match top = ranked.matches().getFirst();
        if (!OnnxNliJudge.isConfigured()) {
            return new Result(top.text(), top.score(), new EvidenceJudge.Result(
                EvidenceJudge.Verdict.UNRESOLVED, null, "No NLI model is configured."
            ));
        }

        EvidenceJudge.Result judgment = core.run(
            OnnxNliJudge.class, new EvidenceJudge.Input(top.text(), input.claim())
        ).await();
        return new Result(top.text(), top.score(), judgment);
    }
}
