package escoria.callable.semantic;

import java.util.Objects;
import java.util.Optional;

public record Judgment(boolean satisfied, Optional<TextRange> match) {
    public Judgment {
        Objects.requireNonNull(match, "match");
    }
}
