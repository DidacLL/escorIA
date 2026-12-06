package escoria.callable.semantic;

import java.util.Objects;

public record TextPair(String left, String right) {
    public TextPair {
        Objects.requireNonNull(left, "left");
        Objects.requireNonNull(right, "right");
    }
}
