package escoria.callable.semantic;

import java.util.List;
import java.util.Objects;

public record SparseRetrievalRequest(
        SparseText query,
        List<PreparedCandidate<SparseText>> collection,
        int limit) {
    public SparseRetrievalRequest {
        Objects.requireNonNull(query, "query");
        collection = List.copyOf(collection);
    }
}
