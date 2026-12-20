package escoria.operations.reference;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.OptionResolve;

import java.util.LinkedHashSet;
import java.util.function.Consumer;

/** Resolves exact names first, then accepts a unique name within one text edit. */
public class OneEditOptionResolve extends Operation<OptionResolve.Input, OptionResolve.Result> implements OptionResolve {

    public OneEditOptionResolve(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        var exact = new LinkedHashSet<String>();
        var near = new LinkedHashSet<String>();
        String reference = OptionNames.normalize(input.reference());
        if (!reference.isEmpty() && input.options() != null) {
            int[] referencePoints = reference.codePoints().toArray();
            for (var option : input.options()) {
                for (String name : OptionNames.names(option)) {
                    if (reference.equals(name)) {
                        exact.add(option.id());
                    } else if (!name.isEmpty() && oneEditApart(referencePoints, name.codePoints().toArray())) {
                        near.add(option.id());
                    }
                }
            }
        }
        return OptionNames.resolve(exact.isEmpty() ? near : exact);
    }
    /** After the first mismatch, the remaining code points must match exactly. */
    private static boolean oneEditApart(int[] first, int[] second) {
        int[] shorter = first.length <= second.length ? first : second;
        int[] longer = first.length <= second.length ? second : first;
        int lengthDifference = longer.length - shorter.length;
        if (lengthDifference > 1) {
            return false;
        }
        int index = 0;
        while (index < shorter.length && shorter[index] == longer[index]) {
            index++;
        }
        if (index == shorter.length) {
            return lengthDifference == 1;
        }
        int shorterIndex = lengthDifference == 0 ? index + 1 : index;
        int longerIndex = index + 1;
        while (shorterIndex < shorter.length) {
            if (shorter[shorterIndex++] != longer[longerIndex++]) {
                return false;
            }
        }
        return true;
    }
}
