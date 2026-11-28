package escoria.proof.callable.builtins;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.RuntimeBindings;
import java.util.List;

/**
 * Mutates its input in place and returns a mutable MutablePayload so we can verify:
 * 1) live call returns exact object identity (no JSON round-trip)
 * 2) observer snapshots entry input before execute() mutates it and exit output before caller mutates it.
 */
public final class MutatingOperation extends Operation<MutablePayload, MutablePayload> {
    private MutablePayload lastReturned;

    public MutatingOperation(RuntimeBindings bindings) {
        super(bindings);
    }

    public MutablePayload lastReturned() {
        return lastReturned;
    }

    @Override
    protected MutablePayload execute(MutablePayload input) {
        MutablePayload output = new MutablePayload(List.of("captured-size:" + input.items().size()));
        input.items().add("mutated-inside-execute");
        this.lastReturned = output;
        return output;
    }
}
