package escoria.toolkit;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/** Discovers applications exposed by the desktop and requests their launch. */
public interface DesktopApplications {

    /** The identity is supplied by the platform and need not be an executable path. */
    record Application(String id, String title) {}

    /** Returns the implementation for this system, if available. */
    static Optional<DesktopApplications> system() {
        return WindowsDesktop.isSupported() ? Optional.of(new WindowsApplications()) : Optional.empty();
    }

    /**
     * Discovers launchable entries exposed through the desktop for the current user.
     * On Windows this is the Start menu, which may omit other installed applications.
     */
    List<Application> discover() throws IOException, InterruptedException;

    /** Requests launch of a discovered entry. Successful dispatch does not imply it is ready. */
    void launch(Application application) throws IOException;
}
