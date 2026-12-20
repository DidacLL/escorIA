package escoria.operations.reference;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.OptionResolve;

import java.util.LinkedHashSet;
import java.util.function.Consumer;

/** Resolves an exact name or owner-supplied alias after case and whitespace normalization. */
public class ExactOptionResolve extends Operation<OptionResolve.Input, OptionResolve.Result> implements OptionResolve {

    public ExactOptionResolve(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        var matches = new LinkedHashSet<String>();
        String reference = OptionNames.normalize(input.reference());
        if (!reference.isEmpty() && input.options() != null) {
            for (var option : input.options()) {
                if (OptionNames.names(option).contains(reference)) {
                    matches.add(option.id());
                }
            }
        }
        return OptionNames.resolve(matches);
    }
}
