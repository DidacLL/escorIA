package escoria.callable.files;

import java.nio.file.Path;
import java.util.Objects;

public record WriteTextInput(Path path, String text, String charset, Collision collision) {
    public WriteTextInput {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(charset, "charset");
        Objects.requireNonNull(collision, "collision");
    }
}
