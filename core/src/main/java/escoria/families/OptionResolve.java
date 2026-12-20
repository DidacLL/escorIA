package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.reference.ExactAliasResolve;
import escoria.routines.CascadeOptionResolveRoutine;

import java.util.List;

/** Resolves a name or reference to one of the options supplied by the caller. */
public interface OptionResolve extends Family<OptionResolve.Input, OptionResolve.Result> {

    record Option(String id, String name, List<String> aliases) {
        public Option {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("An option must have an ID.");
            }
        }
    }

    /** Option IDs distinguish candidates even when they have a name or alias in common. */
    record Input(String reference, List<Option> options) {}

    enum Status { SELECTED, AMBIGUOUS, UNRESOLVED }

    /** Ambiguous IDs identify competing candidates at the selected method's best match. */
    record Result(Status status, String optionId, List<String> ambiguousIds) {}

    static Class<? extends Operation<Input, Result>> fastest() {
        return ExactAliasResolve.class;
    }

    static Class<? extends Operation<Input, Result>> best() {
        return CascadeOptionResolveRoutine.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return CascadeOptionResolveRoutine.class;
    }
}
