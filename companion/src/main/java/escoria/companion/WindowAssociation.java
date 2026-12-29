package escoria.companion;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Immutable OS-agnostic snapshot of a desktop window currently associated with the Companion.
 *
 * <p>Native window detection is delegated to the platform {@link WindowDetector} implementation;
 * on unsupported or headless environments, {@link #windowAtCursor(long)} returns
 * {@link Optional#empty()} without failing.
 */
public record WindowAssociation(
    long windowHandle,
    long processId,
    String windowTitle,
    String processName,
    int left,
    int top,
    int right,
    int bottom
) {

    private static final int SHORT_LABEL_MAX_LENGTH = 32;
    private static final WindowDetector DETECTOR = WindowDetector.platformDefault();

    public WindowAssociation {
        windowTitle = windowTitle == null ? "" : windowTitle;
        processName = processName == null ? "" : processName;
    }

    /** Returns a compact display label built from the window title, falling back to process name. */
    public String shortLabel() {
        String raw = windowTitle.isBlank() ? processName : windowTitle;
        String trimmed = raw.strip();
        if (trimmed.isEmpty()) {
            return "";
        }
        return trimmed.length() <= SHORT_LABEL_MAX_LENGTH
            ? trimmed
            : trimmed.substring(0, SHORT_LABEL_MAX_LENGTH - 1) + "…";
    }

    /**
     * Returns {@code true} when {@code (screenX, screenY)} lies within {@code thresholdPx} pixels
     * (Euclidean distance) of any of the four window corners.
     */
    public boolean isNearCorner(double screenX, double screenY, double thresholdPx) {
        if (thresholdPx < 0 || !Double.isFinite(thresholdPx)
            || !Double.isFinite(screenX) || !Double.isFinite(screenY)) {
            return false;
        }
        double[] corner = nearestCorner(screenX, screenY);
        double dx = screenX - corner[0];
        double dy = screenY - corner[1];
        return (dx * dx + dy * dy) <= thresholdPx * thresholdPx;
    }

    /** Returns the {@code {x, y}} coordinates of whichever window corner is closest to the point. */
    public double[] nearestCorner(double screenX, double screenY) {
        double cornerX = Math.abs(screenX - left) <= Math.abs(screenX - right) ? left : right;
        double cornerY = Math.abs(screenY - top) <= Math.abs(screenY - bottom) ? top : bottom;
        return new double[] { cornerX, cornerY };
    }

    /** Window under the cursor together with its position in the same native coordinate space. */
    public record CursorTarget(WindowAssociation window, int x, int y) {}

    /**
     * Detects the topmost visible desktop window beneath the user's cursor, excluding any window
     * owned by {@code excludedProcessId}.
     */
    public static Optional<CursorTarget> windowAtCursor(long excludedProcessId) {
        return DETECTOR.windowAtCursor(excludedProcessId);
    }

    Optional<WindowAssociation> refresh() {
        return DETECTOR.refresh(this);
    }

    static Optional<WindowDetector.NativeMonitor> monitorAt(int nativeX, int nativeY) {
        return DETECTOR.monitorAt(nativeX, nativeY);
    }

    static double doubleClickTimeMillis() {
        return DETECTOR.doubleClickTimeMillis();
    }

    static String resolveProcessName(long pid) {
        return ProcessHandle.of(pid)
            .flatMap(handle -> handle.info().command())
            .map(WindowAssociation::fileNameOf)
            .orElse("");
    }

    private static String fileNameOf(String command) {
        if (command == null || command.isBlank()) {
            return "";
        }
        try {
            Path fileName = Path.of(command).getFileName();
            return fileName == null ? "" : fileName.toString();
        } catch (InvalidPathException ignored) {
            int slash = Math.max(command.lastIndexOf('\\'), command.lastIndexOf('/'));
            return slash >= 0 && slash + 1 < command.length() ? command.substring(slash + 1) : command;
        }
    }
}
