package escoria.callable.files;

import java.nio.file.Path;
import java.util.Objects;

public record WriteBytesInput(Path path, byte[] bytes, Collision collision) {
    public WriteBytesInput {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(bytes, "bytes");
        Objects.requireNonNull(collision, "collision");
    }
}
