package escoria.routines;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.core.Routine;
import escoria.families.EvidenceJudge;
import escoria.families.TextRank;
import escoria.operations.LexicalTextRank;
import escoria.operations.OnnxNliJudge;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Retrieves one relevant passage and uses an explicitly configured NLI model to assess it. */
public class NarrowAndJudgeRoutine extends Routine<NarrowAndJudgeRoutine.Input, NarrowAndJudgeRoutine.Result> {

    private final Class<? extends Operation<TextRank.Input, TextRank.Result>> ranker;
    private final Predicate<TextRank.Match> isRelevant;
    private final Class<? extends Operation<EvidenceJudge.Input, EvidenceJudge.Result>> judge;

    public record Input(String claim, List<String> passages) {}

    public record Result(String selectedPassage, double retrievalScore, EvidenceJudge.Result judgment) {}

    public NarrowAndJudgeRoutine(Core core) {
        // A positive BM25 score means there is at least one query term in the passage.
        this(core, LexicalTextRank.class, match -> match.score() > 0.0, OnnxNliJudge.class);
    }

    /** Supplies each Operation and the relevance rule for the chosen ranker's scores. */
    public NarrowAndJudgeRoutine(
        Core core,
        Class<? extends Operation<TextRank.Input, TextRank.Result>> ranker,
        Predicate<TextRank.Match> isRelevant,
        Class<? extends Operation<EvidenceJudge.Input, EvidenceJudge.Result>> judge
    ) {
        super(core);
        this.ranker = Objects.requireNonNull(ranker);
        this.isRelevant = Objects.requireNonNull(isRelevant);
        this.judge = Objects.requireNonNull(judge);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        TextRank.Result ranked = core.run(
            ranker, new TextRank.Input(input.claim(), input.passages(), 1)
        ).await();

        if (ranked.matches().isEmpty() || !isRelevant.test(ranked.matches().getFirst())) {
            return new Result("", 0.0, new EvidenceJudge.Result(
                EvidenceJudge.Verdict.UNRESOLVED, null, "The ranking did not yield a relevant passage."
            ));
        }

        TextRank.Match top = ranked.matches().getFirst();
        // Keep the passage for inspection even if the default judge has no model.
        if (judge == OnnxNliJudge.class && !OnnxNliJudge.isConfigured()) {
            return new Result(top.text(), top.score(), new EvidenceJudge.Result(
                EvidenceJudge.Verdict.UNRESOLVED, null, "No NLI model is configured."
            ));
        }

        EvidenceJudge.Result judgment = core.run(
            judge, new EvidenceJudge.Input(top.text(), input.claim())
        ).await();
        return new Result(top.text(), top.score(), judgment);
    }
}
