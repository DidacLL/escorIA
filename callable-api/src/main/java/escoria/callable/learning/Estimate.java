package escoria.callable.learning;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;

public record Estimate(Optional<BigDecimal> value, long count) {
    public Estimate {
        Objects.requireNonNull(value, "value");
    }
}
