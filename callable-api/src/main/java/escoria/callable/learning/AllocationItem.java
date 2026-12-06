package escoria.callable.learning;

import java.util.List;
import java.util.Objects;

public record AllocationItem(String id, long demand, List<String> eligibleDestinations) {
    public AllocationItem {
        Objects.requireNonNull(id, "id");
        eligibleDestinations = List.copyOf(eligibleDestinations);
    }
}
