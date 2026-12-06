package escoria.callable.files;

import java.nio.file.Path;
import java.util.Objects;

public record SourceRef(Path path, Integer pageNumber) {
    public SourceRef {
        Objects.requireNonNull(path, "path");
    }
}
