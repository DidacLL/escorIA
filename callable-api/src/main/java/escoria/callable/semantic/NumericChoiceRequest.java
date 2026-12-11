package escoria.callable.semantic;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;

/** Quantities expressed in a common unit, indexed by the caller's candidate IDs. */
public record NumericChoiceRequest(Map<String, BigDecimal> quantities, Direction direction) {
    public NumericChoiceRequest {
        quantities = Map.copyOf(quantities);
        Objects.requireNonNull(direction, "direction");
        for (String id : quantities.keySet()) {
            if (id.isBlank()) throw new IllegalArgumentException("Candidate ID must not be blank");
        }
    }

    public enum Direction { MINIMUM, MAXIMUM }
}

