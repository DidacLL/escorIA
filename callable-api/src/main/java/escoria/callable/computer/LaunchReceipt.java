package escoria.callable.computer;

import java.util.Objects;
import java.util.OptionalLong;

public record LaunchReceipt(ApplicationRef ref, OptionalLong startedPid) {
    public LaunchReceipt {
        Objects.requireNonNull(ref, "ref");
        Objects.requireNonNull(startedPid, "startedPid");
    }
}
