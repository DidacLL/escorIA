package escoria.callable.computer;

import java.util.List;
import java.util.Objects;

public record OwnerChoiceRequest(String prompt, List<String> alternatives) {
    public OwnerChoiceRequest {
        Objects.requireNonNull(prompt, "prompt");
        alternatives = List.copyOf(alternatives);
    }
}
