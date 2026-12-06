package escoria.callable.files;

import java.nio.file.Path;
import java.util.Objects;

public record DocumentTextInput(Path path, DocumentFormat format, String charset) {
    public DocumentTextInput {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(format, "format");
    }
}
