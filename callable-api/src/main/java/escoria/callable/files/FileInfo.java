package escoria.callable.files;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Objects;

public record FileInfo(
        Path path,
        EntryKind kind,
        Long sizeBytes,
        Instant lastModified,
        Instant lastAccess,
        Instant creationTime) {
    public FileInfo {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(lastModified, "lastModified");
        Objects.requireNonNull(lastAccess, "lastAccess");
        Objects.requireNonNull(creationTime, "creationTime");
    }
}
