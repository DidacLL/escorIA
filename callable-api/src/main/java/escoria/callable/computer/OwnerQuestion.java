package escoria.callable.computer;

import java.util.Objects;

public record OwnerQuestion(String prompt) {
    public OwnerQuestion {
        Objects.requireNonNull(prompt, "prompt");
    }
}
