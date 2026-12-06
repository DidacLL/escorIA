package escoria.callable.semantic;

import java.util.Objects;

public record PreparedCandidate<V>(String id, V representation) {
    public PreparedCandidate {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(representation, "representation");
    }
}
