package escoria.callable.semantic;

import java.util.List;
import java.util.Map;

public record WeightedSelectionRequest(List<WeightedCandidate> candidates, Map<String, Double> weights) {
    public WeightedSelectionRequest {
        candidates = List.copyOf(candidates);
        weights = Map.copyOf(weights);
    }
}
