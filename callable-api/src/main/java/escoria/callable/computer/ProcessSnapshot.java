package escoria.callable.computer;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record ProcessSnapshot(Instant observedAt, List<ProcessInfo> processes) {
    public ProcessSnapshot {
        Objects.requireNonNull(observedAt, "observedAt");
        processes = List.copyOf(processes);
    }
}
