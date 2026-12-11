package escoria.callable.semantic;

import java.util.Map;

public record NumericJudgmentRequest(Map<String, Double> observations, Map<String, NumericBounds> bounds) {
    public NumericJudgmentRequest {
        observations = Map.copyOf(observations);
        bounds = Map.copyOf(bounds);
    }
}
