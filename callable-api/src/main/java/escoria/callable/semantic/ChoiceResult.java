package escoria.callable.semantic;

import java.util.Objects;
import java.util.Optional;

public record ChoiceResult(Optional<String> selectedId) {
    public ChoiceResult {
        Objects.requireNonNull(selectedId, "selectedId");
    }
}
