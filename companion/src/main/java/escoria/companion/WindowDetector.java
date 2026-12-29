package escoria.companion;

import java.util.List;
import java.util.Optional;

/**
 * OS-agnostic contract for inspecting desktop windows and resolving native-to-logical snap anchors.
 */
interface WindowDetector {

    /** Native desktop pointer position in platform screen coordinates. */
    record NativePoint(int x, int y) {}

    /** OS-agnostic display geometry passed by JavaFX so platform detectors stay decoupled from JavaFX. */
    record ScreenGeometry(double minX, double minY, double width, double height,
                          double visualMinX, double visualMinY, double visualWidth, double visualHeight,
                          double scaleX, double scaleY) {}

    /** Resolved logical corner snap coordinates (already mapped into JavaFX logical space). */
    record LogicalPoint(double x, double y, ScreenGeometry screen) {}

    /** Captures only the current native pointer position without inspecting desktop windows. */
    default Optional<NativePoint> cursorPosition() {
        return Optional.empty();
    }

    /** Inspects the topmost visible desktop window at {@code (nativeX, nativeY)}, excluding {@code excludedProcessId}. */
    default Optional<WindowAssociation.CursorTarget> windowAt(int nativeX, int nativeY, long excludedProcessId) {
        return Optional.empty();
    }

    Optional<WindowAssociation.CursorTarget> windowAtCursor(long excludedProcessId);

    default Optional<WindowAssociation> refresh(WindowAssociation previous) {
        return Optional.empty();
    }

    /**
     * Converts a detected window's corner point from the detector's coordinate space into JavaFX
     * logical coordinates relative to the cursor's current screen and available display layout,
     * or returns {@code null} when correspondence cannot be established reliably.
     */
    default LogicalPoint resolveCornerPoint(
        WindowAssociation.CursorTarget drop,
        int cornerNativeX,
        int cornerNativeY,
        double pointerLogicalX,
        double pointerLogicalY,
        ScreenGeometry cursorScreen,
        List<ScreenGeometry> allScreens
    ) {
        double logicalX = pointerLogicalX + (cornerNativeX - drop.x()) / cursorScreen.scaleX();
        double logicalY = pointerLogicalY + (cornerNativeY - drop.y()) / cursorScreen.scaleY();
        return new LogicalPoint(logicalX, logicalY, cursorScreen);
    }

    default double snapThresholdNative(double logicalThresholdPx, ScreenGeometry cursorScreen) {
        return logicalThresholdPx;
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
