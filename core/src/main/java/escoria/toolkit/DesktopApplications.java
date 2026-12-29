package escoria.toolkit;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** Discovers and opens applications exposed by the desktop. */
public interface DesktopApplications {

    /** The identity is supplied by the platform and need not be an executable path. */
    record Application(String id, String title) {}

    /** A visible, titled top-level window's current title and owning process. */
    record Window(String title, long processId) {}

    enum HandoffStatus {
        /** The matching, responsive window was observed in the foreground. */
        FOCUSED,
        /** A responsive target was found, but it was not observed in the foreground. */
        FOCUS_NOT_VERIFIED,
        /** No matching window became ready before the wait expired. */
        WINDOW_NOT_READY,
        /** More than one visible window matched. The caller must narrow the selection. */
        AMBIGUOUS
    }

    /** Outcome and whether a launch request was dispatched during this call. */
    record Handoff(HandoffStatus status, boolean launchRequested) {}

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

    /**
     * Reuses a matching window or launches the application if no window matches.
     * The caller identifies the expected window using its title and/or process identity.
     * A launch may be brokered by the desktop, so the launch entry's name is not
     * used to infer which window belongs to it.
     *
     * <p>Waits up to the given positive duration for window readiness and focus,
     * excluding the shell's launch dispatch. Use a fast, nonblocking matcher.
     * A responsive window can receive desktop input; this says nothing about
     * application-specific actions such as a document finishing loading. Focus
     * is observed at a point in time and can change immediately afterwards.
     *
     * @throws IOException if desktop enumeration or launch dispatch fails
     * @throws InterruptedException if interrupted while waiting
     */
    Handoff handoff(Application application, Predicate<Window> target, Duration timeout)
        throws IOException, InterruptedException;
}
