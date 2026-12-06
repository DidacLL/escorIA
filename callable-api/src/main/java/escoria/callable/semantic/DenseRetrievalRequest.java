package escoria.callable.semantic;

import java.util.List;
import java.util.Objects;

public record DenseRetrievalRequest(
        DenseText query,
        List<PreparedCandidate<DenseText>> collection,
        int limit) {
    public DenseRetrievalRequest {
        Objects.requireNonNull(query, "query");
        collection = List.copyOf(collection);
    }
}
