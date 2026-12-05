package escoria.callable.computer;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public record ProcessInfo(
        long pid,
        Optional<String> command,
        Optional<Instant> startTime,
        Optional<Duration> totalCpuTime) {
    public ProcessInfo {
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(startTime, "startTime");
        Objects.requireNonNull(totalCpuTime, "totalCpuTime");
    }
}
