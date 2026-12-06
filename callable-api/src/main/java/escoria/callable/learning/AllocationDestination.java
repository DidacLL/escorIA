package escoria.callable.learning;

import java.util.Objects;

public record AllocationDestination(String id, long capacity) {
    public AllocationDestination {
        Objects.requireNonNull(id, "id");
    }
}
