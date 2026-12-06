package escoria.callable.semantic;

import java.util.List;

public record RetrievedResult(List<ScoredId> hits) {
    public RetrievedResult {
        hits = List.copyOf(hits);
    }
}
