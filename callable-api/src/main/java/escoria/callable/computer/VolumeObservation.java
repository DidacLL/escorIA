package escoria.callable.computer;

import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

public record VolumeObservation(
        Path path,
        OptionalLong totalBytes,
        OptionalLong usableBytes,
        Optional<String> problem) {
    public VolumeObservation {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(totalBytes, "totalBytes");
        Objects.requireNonNull(usableBytes, "usableBytes");
        Objects.requireNonNull(problem, "problem");
    }
}
