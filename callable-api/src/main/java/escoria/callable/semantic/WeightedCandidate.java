package escoria.callable.semantic;

import java.util.Map;
import java.util.Objects;

public record WeightedCandidate(String id, Map<String, Double> attributes) {
    public WeightedCandidate {
        Objects.requireNonNull(id, "id");
        attributes = Map.copyOf(attributes);
    }
}
