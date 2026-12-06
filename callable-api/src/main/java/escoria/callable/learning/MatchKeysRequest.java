package escoria.callable.learning;

import java.util.List;

public record MatchKeysRequest(List<KeyedItem> left, List<KeyedItem> right) {
    public MatchKeysRequest {
        left = List.copyOf(left);
        right = List.copyOf(right);
    }
}
