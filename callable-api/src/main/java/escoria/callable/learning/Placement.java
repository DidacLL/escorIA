package escoria.callable.learning;

import java.util.Objects;

public record Placement(String itemId, String destinationId) {
    public Placement {
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(destinationId, "destinationId");
    }
}
