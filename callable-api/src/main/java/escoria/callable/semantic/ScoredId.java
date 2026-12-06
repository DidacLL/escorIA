package escoria.callable.semantic;

import java.util.Objects;

public record ScoredId(String id, Score score) {
    public ScoredId {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(score, "score");
    }
}
