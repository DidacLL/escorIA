package escoria.callable.files;

import java.nio.file.Path;
import java.util.Objects;

public record TransferFileInput(Path source, Path destination, Collision collision) {
    public TransferFileInput {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(collision, "collision");
    }
}
