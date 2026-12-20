package escoria.families;

import escoria.core.Describe;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.reference.ExactAliasResolve;
import escoria.routines.reference.CascadeOptionResolveRoutine;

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
    @Describe("Reference string and candidate options (with IDs, names, and aliases) to resolve.")
    record Input(
        @Describe("User or text reference to match against the options.") String reference,
        @Describe("Candidate options with unique IDs, display names, and optional aliases.") List<Option> options
    ) {}

    enum Status { SELECTED, AMBIGUOUS, UNRESOLVED }

    /** Ambiguous IDs identify competing candidates at the selected method's best match. */
    @Describe("Resolution outcome: uniquely selected option, ambiguous competitors, or unresolved.")
    record Result(
        @Describe("Outcome status: SELECTED, AMBIGUOUS, or UNRESOLVED.") Status status,
        @Describe("Selected option ID when status is SELECTED, otherwise null.") String optionId,
        @Describe("Competing option IDs when status is AMBIGUOUS.") List<String> ambiguousIds
    ) {}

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
