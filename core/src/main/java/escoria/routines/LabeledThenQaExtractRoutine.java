package escoria.routines;

import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.TextExtract;
import escoria.operations.extraction.LabeledFieldExtract;
import escoria.operations.extraction.OnnxQaExtract;

import java.util.function.Consumer;

/** Tries explicit source labels first, then uses a configured QA model when the requested label is absent. */
public class LabeledThenQaExtractRoutine extends Routine<TextExtract.Input, TextExtract.Result> implements TextExtract {

    public LabeledThenQaExtractRoutine(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        Result direct = core.run(LabeledFieldExtract.class, input).await();
        // Conflicting or empty values on an explicit field are a reason to abstain.
        if (direct.found() || LabeledFieldExtract.hasLabel(input) || !OnnxQaExtract.isConfigured()) {
            return direct;
        }
        return core.run(OnnxQaExtract.class, input).await();
    }
}
