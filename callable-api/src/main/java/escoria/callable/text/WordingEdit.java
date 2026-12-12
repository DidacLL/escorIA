package escoria.callable.text;

import java.util.Objects;

/** A replacement at a half-open UTF-16 range in the unchanged input text. */
public record WordingEdit(int startInclusive, int endExclusive, String replacement) {
    public WordingEdit {
        Objects.requireNonNull(replacement, "replacement");
        if (startInclusive < 0 || endExclusive < startInclusive) {
            throw new IllegalArgumentException("Invalid wording edit range");
        }
    }
}
