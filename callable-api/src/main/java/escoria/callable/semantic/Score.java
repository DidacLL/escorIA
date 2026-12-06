package escoria.callable.semantic;

import java.util.Objects;

public record Score(String measure, double value) {
    public Score {
        Objects.requireNonNull(measure, "measure");
    }
}
