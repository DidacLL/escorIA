package escoria.toolkit;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

/** Reads visible selected text from desktop applications when exposed by the platform. */
public interface DesktopSelection {

    /**
     * Identifies the originating top-level window and owning process of a desktop selection.
     *
     * @param windowHandle native platform window handle (HWND on Windows)
     * @param processId owning operating-system process identifier
     * @param windowTitle window title observed when the origin was captured
     * @param processName executable or process name when available
     */
    record Origin(long windowHandle, long processId, String windowTitle, String processName) {
        /** Normalizes optional title and process name fields to empty strings when {@code null}. */
        public Origin {
            windowTitle = windowTitle == null ? "" : windowTitle;
            processName = processName == null ? "" : processName;
        }
    }

    /**
     * Selected text recovered together with its originating window metadata.
     *
     * @param text recovered non-blank selected text
     * @param origin originating window and process metadata
     */
    record Selection(String text, Origin origin) {
        /** Validates that selection text and origin metadata are non-null. */
        public Selection {
            Objects.requireNonNull(text, "Selection text must not be null.");
            Objects.requireNonNull(origin, "Selection origin must not be null.");
        }
    }

    /**
     * Returns the current platform implementation when available.
     *
     * @return platform {@link DesktopSelection} implementation, or empty on unsupported systems
     */
    static Optional<DesktopSelection> system() {
        return WindowsDesktop.isSupported() ? Optional.of(WindowsSelection.INSTANCE) : Optional.empty();
    }

    /**
     * Samples the current pointer. Empty means no readable selection at that position.
     * Call from a background thread. The selection and clipboard are left intact.
     *
     * @return selected text under the pointer, or empty when unavailable
     * @throws IOException if platform selection sampling fails
     * @throws InterruptedException if interrupted while querying the desktop
     */
    Optional<String> underPointer() throws IOException, InterruptedException;

    /**
     * Captures the current foreground window as a selection {@link Origin}, if available.
     *
     * @return current foreground window origin, or empty when unavailable
     * @throws IOException if platform window inspection fails
     * @throws InterruptedException if interrupted while querying the desktop
     */
    default Optional<Origin> currentOrigin() throws IOException, InterruptedException {
        return Optional.empty();
    }

    /**
     * Recovers selected text directly from the specified originating window without requiring
     * the pointer to remain over the text or the window to remain in the foreground.
     * The selection and system clipboard are left intact, and password fields are never read.
     *
     * @param origin originating window captured earlier
     * @return recovered selection and refreshed origin metadata, or empty when unavailable
     * @throws IOException if platform selection recovery fails
     * @throws InterruptedException if interrupted while querying the desktop
     */
    default Optional<Selection> fromOrigin(Origin origin) throws IOException, InterruptedException {
        return Optional.empty();
    }

    /**
     * Reads the current foreground application's selection. If the foreground process is explicitly
     * excluded, attempts the topmost visible, non-minimized, non-excluded window instead. It does
     * not search other windows for a substitute when the chosen window has no accessible selection.
     * Capture an {@link Origin} before moving focus and use {@link #fromOrigin(Origin)} when the
     * originating window is known.
     * The selection and system clipboard are left intact, and password fields are never read.
     *
     * @param excludedProcessIds process IDs to skip (for example, the caller's own UI process)
     * @return recovered selection and its originating window, or empty when none is found
     * @throws IOException if platform selection recovery fails
     * @throws InterruptedException if interrupted while querying the desktop
     */
    default Optional<Selection> recoverSelection(long... excludedProcessIds)
        throws IOException, InterruptedException {
        return Optional.empty();
    }
}
