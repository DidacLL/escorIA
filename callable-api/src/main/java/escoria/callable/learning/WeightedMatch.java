package escoria.callable.learning;

import java.util.Objects;

public record WeightedMatch(Correspondences matches, long totalWeight) {
    public WeightedMatch {
        Objects.requireNonNull(matches, "matches");
    }
}
