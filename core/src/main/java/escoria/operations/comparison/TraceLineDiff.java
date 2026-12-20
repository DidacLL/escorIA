package escoria.operations.comparison;

import com.github.difflib.algorithm.myers.MeyersDiff;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextDiff;

import java.util.function.Consumer;

/** Traces a minimal edit path using Myers' forward search. */
public class TraceLineDiff extends Operation<TextDiff.Input, TextDiff.Result> implements TextDiff {

    public TraceLineDiff(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        return LineDiff.compare(input.original(), input.revised(), new MeyersDiff<>());
    }
}
