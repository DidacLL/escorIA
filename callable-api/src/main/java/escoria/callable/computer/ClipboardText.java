package escoria.callable.computer;

import java.util.Objects;
import java.util.Optional;

public record ClipboardText(Optional<String> text) {
    public ClipboardText {
        Objects.requireNonNull(text, "text");
    }
}
