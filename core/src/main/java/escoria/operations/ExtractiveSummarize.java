package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextSummarize;
import escoria.toolkit.TextProcessing;

import java.util.function.Consumer;

/** Assembles a summary from distinct sentences in the supplied text. */
public class ExtractiveSummarize extends Operation<TextSummarize.Input, TextSummarize.Result>
    implements TextSummarize {

    public ExtractiveSummarize(Core core) {
        super(core);
    }

    @Override
    public TextSummarize.Result execute(TextSummarize.Input input, Consumer<TextSummarize.Result> output) {
        return new TextSummarize.Result(TextProcessing.summarize(input.text(), input.maxSentences()));
    }
}
