package escoria.callable.files;

import java.nio.file.Path;
import java.util.Objects;

public record RenderPdfPageInput(Path path, int pageNumber, int dpi) {
    public RenderPdfPageInput {
        Objects.requireNonNull(path, "path");
    }
}
