package escoria.callable.learning;

import java.util.List;

public record Correspondences(
        List<MatchedPair> pairs,
        List<String> unmatchedLeft,
        List<String> unmatchedRight) {
    public Correspondences {
        pairs = List.copyOf(pairs);
        unmatchedLeft = List.copyOf(unmatchedLeft);
        unmatchedRight = List.copyOf(unmatchedRight);
    }
}
