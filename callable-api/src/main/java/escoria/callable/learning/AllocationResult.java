package escoria.callable.learning;

import java.util.List;
import java.util.Objects;

public record AllocationResult(
        AllocationStatus status,
        List<Placement> placements,
        long visitedNodes) {
    public AllocationResult {
        Objects.requireNonNull(status, "status");
        placements = List.copyOf(placements);
    }
}
