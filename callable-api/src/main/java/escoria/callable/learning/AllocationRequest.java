package escoria.callable.learning;

import java.util.List;

public record AllocationRequest(
        List<AllocationItem> items,
        List<AllocationDestination> destinations,
        long maxNodes,
        long maxMillis) {
    public AllocationRequest {
        items = List.copyOf(items);
        destinations = List.copyOf(destinations);
    }
}
