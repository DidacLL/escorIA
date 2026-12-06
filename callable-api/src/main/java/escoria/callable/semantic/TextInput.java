package escoria.callable.semantic;

import java.util.Objects;

public record TextInput(String text) {
    public TextInput {
        Objects.requireNonNull(text, "text");
    }
}
