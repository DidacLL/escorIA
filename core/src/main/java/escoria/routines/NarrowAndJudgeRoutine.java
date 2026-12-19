package escoria.routines;

import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.EvidenceJudge;
import escoria.families.TextRank;

import java.util.List;
import java.util.function.Consumer;

/**
 * Composed Routine demonstrating problem decomposition: narrows a list of candidate passages
 * using {@link TextRank#fastest()} and judges the top passage against a claim using
 * {@link EvidenceJudge#best(Core)}.
 */
public class NarrowAndJudgeRoutine extends Routine<NarrowAndJudgeRoutine.Input, NarrowAndJudgeRoutine.Result> {

    public record Input(String claim, List<String> passages, int shortlistSize) {}

    public record Result(
        String selectedPassage,
        double retrievalScore,
        EvidenceJudge.Verdict verdict,
        double confidence,
        String explanation
    ) {}

    public NarrowAndJudgeRoutine(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        int k = input.shortlistSize() > 0 ? input.shortlistSize() : 3;
        TextRank.Result ranked = core.run(
            TextRank.fastest(),
            new TextRank.Input(input.claim(), input.passages(), k, null)
        ).await();

        if (ranked.matches().isEmpty()) {
            return new Result("", 0.0, EvidenceJudge.Verdict.NEUTRAL, 0.0, "No candidate passages.");
        }
        TextRank.Match top = ranked.matches().get(0);
        EvidenceJudge.Result judgment = core.run(
            EvidenceJudge.best(core),
            new EvidenceJudge.Input(top.text(), input.claim())
        ).await();

        return new Result(
            top.text(), top.score(),
            judgment.verdict(), judgment.confidence(), judgment.explanation()
        );
    }
}
