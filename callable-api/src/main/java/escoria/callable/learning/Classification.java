package escoria.callable.learning;

import java.util.Objects;
import java.util.Optional;

public record Classification(Optional<String> label) {
    public Classification {
        Objects.requireNonNull(label, "label");
    }
}
