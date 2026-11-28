package escoria.proof.callable.builtins;

import java.util.ArrayList;
import java.util.List;

/**
 * Intentionally mutable carrier to test pre-mutation snapshot capture at the call boundary.
 */
public final class MutablePayload {
    private final List<String> items;

    public MutablePayload(List<String> initial) {
        this.items = new ArrayList<>(initial);
    }

    public List<String> items() {
        return items;
    }

    @Override
    public String toString() {
        return "MutablePayload" + items;
    }
}
