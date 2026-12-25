package escoria.toolkit;

import java.io.IOException;
import java.util.Optional;

/** Reads the visible selected text under the pointer when the application exposes it to accessibility. */
public interface DesktopSelection {

    /** Returns the current platform implementation when available. */
    static Optional<DesktopSelection> system() {
        return WindowsDesktop.isSupported() ? Optional.of(WindowsSelection.INSTANCE) : Optional.empty();
    }

    /**
     * Samples the current pointer. Empty means no readable selection at that position.
     * Call from a background thread. The selection and clipboard are left intact.
     */
    Optional<String> underPointer() throws IOException, InterruptedException;
}
