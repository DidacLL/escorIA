package escoria.callable.semantic;

import java.util.List;
import java.util.Objects;

public record CriterionChoiceRequest(String criterion, List<TextCandidate> candidates) {
    public CriterionChoiceRequest {
        Objects.requireNonNull(criterion, "criterion");
        candidates = List.copyOf(candidates);
    }
}
