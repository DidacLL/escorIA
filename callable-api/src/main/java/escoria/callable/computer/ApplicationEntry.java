package escoria.callable.computer;

import java.util.Objects;

public record ApplicationEntry(ApplicationRef ref, String displayName) {
    public ApplicationEntry {
        Objects.requireNonNull(ref, "ref");
        Objects.requireNonNull(displayName, "displayName");
    }
}
