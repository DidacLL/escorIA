package escoria.companion;

import java.util.Optional;

/**
 * OS-agnostic contract for inspecting the topmost desktop window beneath the user's cursor.
 */
interface WindowDetector {

    record NativeMonitor(int left, int top, int right, int bottom, double scaleX, double scaleY) {
        int width() { return right - left; }
        int height() { return bottom - top; }
        boolean contains(int x, int y) { return x >= left && x < right && y >= top && y < bottom; }
    }

    Optional<WindowAssociation.CursorTarget> windowAtCursor(long excludedProcessId);

    default Optional<WindowAssociation> refresh(WindowAssociation previous) {
        return Optional.empty();
    }

    default Optional<NativeMonitor> monitorAt(int nativeX, int nativeY) {
        return Optional.empty();
    }

    default double doubleClickTimeMillis() {
        return 500.0;
    }

    static WindowDetector platformDefault() {
        if (!Boolean.getBoolean("java.awt.headless") && WindowsWindowDetector.isSupported()) {
            return new WindowsWindowDetector();
        }
        return excludedProcessId -> Optional.empty();
    }
}
