package escoria.callable.learning;

import java.util.List;

public record WeightedMatchRequest(
        List<String> leftIds,
        List<String> rightIds,
        List<PairEvidence> evidence) {
    public WeightedMatchRequest {
        leftIds = List.copyOf(leftIds);
        rightIds = List.copyOf(rightIds);
        evidence = List.copyOf(evidence);
    }
}
