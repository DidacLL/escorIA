package escoria.callable.learning;

import java.math.BigDecimal;
import java.util.List;

public record Observations(List<BigDecimal> values) {
    public Observations {
        values = List.copyOf(values);
    }
}
