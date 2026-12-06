package escoria.callable.computer;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

public record SystemObservation(
        Instant observedAt,
        String osName,
        String osVersion,
        String architecture,
        int availableProcessors,
        OptionalLong totalMemoryBytes,
        OptionalLong freeMemoryBytes,
        List<VolumeObservation> volumes,
        List<ScreenInfo> screens,
        Optional<String> screenProblem) {
    public SystemObservation {
        Objects.requireNonNull(observedAt, "observedAt");
        Objects.requireNonNull(osName, "osName");
        Objects.requireNonNull(osVersion, "osVersion");
        Objects.requireNonNull(architecture, "architecture");
        Objects.requireNonNull(totalMemoryBytes, "totalMemoryBytes");
        Objects.requireNonNull(freeMemoryBytes, "freeMemoryBytes");
        volumes = List.copyOf(volumes);
        screens = List.copyOf(screens);
        Objects.requireNonNull(screenProblem, "screenProblem");
    }
}
