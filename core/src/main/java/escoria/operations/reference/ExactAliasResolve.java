package escoria.operations.reference;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.OptionResolve;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.function.Consumer;

/** Resolves an exact name or owner-supplied alias after case and whitespace normalization. */
@Describe(title = "Exact Option Resolve", advanced = true, value = "Picks an option when the input matches its name or alias exactly (ignoring case and spacing).")
public class ExactAliasResolve extends Operation<OptionResolve.Input, OptionResolve.Result> implements OptionResolve {

    public ExactAliasResolve(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input");
        var matches = new LinkedHashSet<String>();
        String reference = OptionNames.normalize(input.reference());
        if (!reference.isEmpty() && input.options() != null) {
            for (var option : input.options()) {
                if (option != null && OptionNames.names(option).contains(reference)) {
                    matches.add(option.id());
                }
            }
        }
        return OptionNames.resolve(matches);
    }
}
