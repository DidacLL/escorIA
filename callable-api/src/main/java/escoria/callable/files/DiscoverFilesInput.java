package escoria.callable.files;

import java.nio.file.Path;
import java.util.Objects;

public record DiscoverFilesInput(Path root, int maxDepth, int maxEntries) {
    public DiscoverFilesInput {
        Objects.requireNonNull(root, "root");
    }
}
