package escoria.routines;

import escoria.core.Core;
import escoria.core.ResumableRoutine;
import escoria.families.TextRank;
import escoria.families.TextSummarize;
import escoria.operations.summarization.ExtractiveSummarize;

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

    private static final int RANK_PASSAGES = 0;
    private static final int SUMMARIZE_PASSAGES = 1;
    private static final int DEFAULT_PASSAGE_COUNT = 3;
    private static final int DEFAULT_SENTENCE_COUNT = 3;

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
        if (position == RANK_PASSAGES) {
            int passagesToKeep = input.topK() > 0 ? input.topK() : DEFAULT_PASSAGE_COUNT;
            TextRank.Result ranked = core.run(
                TextRank.best(core), new TextRank.Input(input.query(), input.passages(), passagesToKeep)
            ).await();

            String selectedText = ranked.matches().stream()
                .map(TextRank.Match::text)
                .collect(Collectors.joining("\n\n"));
            int selectedCount = ranked.matches().size();

            // Retain the selected material so restarting can skip the ranking Run.
            recordCheckpoint.accept(SUMMARIZE_PASSAGES, new Object[]{selectedCount, selectedText});
            return summarize(input, selectedCount, selectedText);
        }
        if (position == SUMMARIZE_PASSAGES) {
            int selectedCount = ((Number) values[0]).intValue();
            String selectedText = (String) values[1];
            return summarize(input, selectedCount, selectedText);
        }
        throw new IllegalStateException("Unknown checkpoint: " + position);
    }

    private Result summarize(Input input, int selectedCount, String selectedText) {
        int maxSentences = input.maxSentences() > 0 ? input.maxSentences() : DEFAULT_SENTENCE_COUNT;
        TextSummarize.Result summary = core.run(
            ExtractiveSummarize.class, new TextSummarize.Input(selectedText, maxSentences)
        ).await();
        return new Result(selectedCount, summary.summary());
    }
}
