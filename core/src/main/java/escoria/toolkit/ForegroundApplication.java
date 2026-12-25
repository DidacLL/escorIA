package escoria.toolkit;

import java.util.Optional;
import java.util.OptionalLong;

/** Identifies the process owning the foreground window, when the desktop exposes that information. */
public interface ForegroundApplication {

    /** Returns the implementation for this system, if available. */
    static Optional<ForegroundApplication> system() {
        return WindowsDesktop.isSupported() ? Optional.of(WindowsDesktop.INSTANCE) : Optional.empty();
    }

    /**
     * Samples the process ID at the time of the call. A caller can use {@link ProcessHandle#of(long)}
     * to inspect it if the process is still running.
     */
    OptionalLong processId();
}
