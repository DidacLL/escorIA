package escoria.callable.semantic;

import java.util.List;

public record RankedResult(List<ScoredId> items) {
    public RankedResult {
        items = List.copyOf(items);
    }
}
