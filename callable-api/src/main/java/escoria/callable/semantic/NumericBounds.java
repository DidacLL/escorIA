package escoria.callable.semantic;

import java.util.Objects;
import java.util.Optional;

public record NumericBounds(Optional<Double> minimum, Optional<Double> maximum) {
    public NumericBounds {
        Objects.requireNonNull(minimum, "minimum");
        Objects.requireNonNull(maximum, "maximum");
    }
}
