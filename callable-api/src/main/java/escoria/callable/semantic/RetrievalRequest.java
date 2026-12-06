package escoria.callable.semantic;

import java.util.List;
import java.util.Objects;

public record RetrievalRequest(String query, List<TextCandidate> collection, int limit) {
    public RetrievalRequest {
        Objects.requireNonNull(query, "query");
        collection = List.copyOf(collection);
    }
}
