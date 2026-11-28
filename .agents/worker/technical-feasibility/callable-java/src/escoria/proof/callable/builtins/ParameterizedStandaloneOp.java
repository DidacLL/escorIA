package escoria.proof.callable.builtins;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.RuntimeBindings;
import java.util.List;
import java.util.Optional;

/**
 * Standalone Operation with parameterized input and output types (no family interface),
 * used to verify type-erasure limits of OperationLookup.require(id, Class<I>, Class<O>).
 */
public final class ParameterizedStandaloneOp
        extends Operation<List<String>, Optional<String>> {
    public ParameterizedStandaloneOp(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected Optional<String> execute(List<String> input) {
        return input.isEmpty() ? Optional.empty() : Optional.of(String.join("|", input));
    }
}
