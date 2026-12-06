package escoria.callable.learning;

import java.util.Objects;

public record PairEvidence(String leftId, String rightId, int weight) {
    public PairEvidence {
        Objects.requireNonNull(leftId, "leftId");
        Objects.requireNonNull(rightId, "rightId");
    }
}
