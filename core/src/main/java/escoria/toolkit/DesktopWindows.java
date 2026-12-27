package escoria.toolkit;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Platform-safe desktop window geometry and lookup helpers.
 *
 * <p>On Windows, delegates to Win32 FFM bindings in {@link WindowsAppWindows} so frontends
 * (e.g. Companion window attachment) and Routines (e.g. active-window capture) can locate windows
 * and track their screen bounds without pulling AWT types into non-AWT callers. Returns empty
 * values on platforms without a native binding.
 */
public final class DesktopWindows {

    /**
     * Screen rectangle of a visible desktop window in native Win32 <b>physical</b> pixels
     * (excluding DWM invisible drop-shadow borders when available). Callers using AWT/JavaFX
     * logical DIPs should scale by the target screen's DPI scale factor.
     */
    public record WindowBounds(int x, int y, int width, int height) {
        public boolean contains(int screenX, int screenY) {
            return screenX >= x && screenX < x + width && screenY >= y && screenY < y + height;
        }
    }

    /** Visible desktop window snapshot with its native handle, owning PID, title, and screen bounds. */
    public record DesktopWindow(long handle, long processId, String title, WindowBounds bounds) {}

    private DesktopWindows() {}

    /** Returns the current foreground window with its screen bounds, when available. */
    public static Optional<DesktopWindow> foreground() throws IOException {
        if (!WindowsDesktop.isSupported()) {
            return Optional.empty();
        }
        return WindowsAppWindows.foregroundWindow();
    }

    /**
     * Returns the top-level visible window under native <b>physical</b> screen pixel coordinates
     * {@code (screenX, screenY)}, skipping windows owned by {@code excludeProcessId} (pass
     * {@code -1} to include all processes).
     */
    public static Optional<DesktopWindow> atPoint(int screenX, int screenY, long excludeProcessId)
        throws IOException {
        if (!WindowsDesktop.isSupported()) {
            return Optional.empty();
        }
        return WindowsAppWindows.windowAt(screenX, screenY, excludeProcessId);
    }

    /** Returns the current screen bounds of {@code windowHandle}, or empty if closed/hidden. */
    public static Optional<WindowBounds> boundsOf(long windowHandle) throws IOException {
        if (!WindowsDesktop.isSupported()) {
            return Optional.empty();
        }
        return WindowsAppWindows.bounds(windowHandle);
    }

    /** Returns {@code true} if {@code windowHandle} is an existing, visible, non-minimized window. */
    public static boolean isVisible(long windowHandle) throws IOException {
        if (!WindowsDesktop.isSupported()) {
            return false;
        }
        return WindowsAppWindows.isVisibleHandle(windowHandle);
    }

    /** Lists currently visible, non-minimized top-level windows with their screen bounds. */
    public static List<DesktopWindow> listVisible() throws IOException {
        if (!WindowsDesktop.isSupported()) {
            return List.of();
        }
        return WindowsAppWindows.visibleWindowsWithBounds();
    }
}
