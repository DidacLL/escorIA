package escoria.callable.computer;

import java.util.Objects;

public record ApplicationRef(String kind, String identity) {
    public ApplicationRef {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(identity, "identity");
    }
}
