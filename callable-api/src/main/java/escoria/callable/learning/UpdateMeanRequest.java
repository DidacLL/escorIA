package escoria.callable.learning;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

public record UpdateMeanRequest(MeanState previous, List<BigDecimal> added) {
    public UpdateMeanRequest {
        Objects.requireNonNull(previous, "previous");
        added = List.copyOf(added);
    }
}
