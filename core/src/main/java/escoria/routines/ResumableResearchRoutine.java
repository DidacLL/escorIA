package escoria.routines;

import escoria.core.Core;
import escoria.core.ResumableRoutine;
import escoria.families.TextRank;
import escoria.families.TextSummarize;
import escoria.operations.ExtractiveSummarize;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Multi-step {@link ResumableRoutine} that ranks relevant passages, records a checkpoint with the
 * selected text so it can resume across a Core restart, and summarizes the retained material.
 */
public class ResumableResearchRoutine
    extends ResumableRoutine<ResumableResearchRoutine.Input, ResumableResearchRoutine.Result> {

    public record Input(String query, List<String> passages, int topK, int maxSentences) {}

    public record Result(int selectedCount, String summary) {}

    public ResumableResearchRoutine(Core core) {
        super(core);
    }

    @Override
    public Result execute(
        Input input,
        Consumer<Result> output,
        int position,
        Object[] values,
        BiConsumer<Integer, Object[]> recordCheckpoint
    ) {
        String combined = "";
        int selectedCount = 0;

        switch (position) {
            case 0: {
                int k = input.topK() > 0 ? input.topK() : 3;
                TextRank.Result ranked = core.run(
                    TextRank.best(core),
                    new TextRank.Input(input.query(), input.passages(), k)
                ).await();

                selectedCount = ranked.matches().size();
                combined = ranked.matches().stream()
                    .map(TextRank.Match::text)
                    .collect(Collectors.joining("\n\n"));

                recordCheckpoint.accept(1, new Object[]{selectedCount, combined});
                // fall through into stage 1 in memory
            }
            case 1: {
                if (position == 1) {
                    selectedCount = ((Number) values[0]).intValue();
                    combined = (String) values[1];
                }
                TextSummarize.Result summarized = core.run(
                    ExtractiveSummarize.class,
                    new TextSummarize.Input(combined, input.maxSentences() > 0 ? input.maxSentences() : 3)
                ).await();
                return new Result(selectedCount, summarized.summary());
            }
            default:
                throw new IllegalStateException("Unknown checkpoint: " + position);
        }
    }
}
