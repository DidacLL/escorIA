package escoria.callable.text;

import java.util.Objects;

public record ReformulationResult(String text) {
    public ReformulationResult {
        Objects.requireNonNull(text, "text");
    }
}
