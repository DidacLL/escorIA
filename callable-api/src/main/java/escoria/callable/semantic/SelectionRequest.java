package escoria.callable.semantic;

import java.util.List;
import java.util.Objects;

public record SelectionRequest(String query, List<TextCandidate> candidates) {
    public SelectionRequest {
        Objects.requireNonNull(query, "query");
        candidates = List.copyOf(candidates);
    }
}
