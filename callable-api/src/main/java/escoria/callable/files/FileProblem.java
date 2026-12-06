package escoria.callable.files;

import java.nio.file.Path;
import java.util.Objects;

public record FileProblem(Path path, String message) {
    public FileProblem {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(message, "message");
    }
}
