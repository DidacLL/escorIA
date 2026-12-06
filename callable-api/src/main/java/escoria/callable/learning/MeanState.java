package escoria.callable.learning;

import java.math.BigDecimal;
import java.util.Objects;

public record MeanState(long count, BigDecimal sum) {
    public MeanState {
        Objects.requireNonNull(sum, "sum");
    }
}
