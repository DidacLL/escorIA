package escoria.callable.files;

import java.nio.file.Path;
import java.util.Objects;

public record ReadTextInput(Path path, String charset) {
    public ReadTextInput {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(charset, "charset");
    }
}
