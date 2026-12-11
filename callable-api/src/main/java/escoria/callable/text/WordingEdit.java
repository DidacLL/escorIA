package escoria.callable.text;

import java.util.Objects;

public record WordingEdit(int startInclusive, int endExclusive, String replacement) {
    public WordingEdit {
        Objects.requireNonNull(replacement, "replacement");
    }
}
