package escoria.callable.learning;

import java.util.Objects;

public record MatchedPair(String leftId, String rightId) {
    public MatchedPair {
        Objects.requireNonNull(leftId, "leftId");
        Objects.requireNonNull(rightId, "rightId");
    }
}
