package escoria.companion;

import java.util.Optional;

/**
 * OS-agnostic contract for inspecting the topmost desktop window beneath the user's cursor.
 */
interface WindowDetector {

    Optional<WindowAssociation.CursorTarget> windowAtCursor(long excludedProcessId);

    default Optional<WindowAssociation> refresh(WindowAssociation previous) {
        return Optional.empty();
    }

    static WindowDetector platformDefault() {
        if (!Boolean.getBoolean("java.awt.headless") && WindowsWindowDetector.isSupported()) {
            return new WindowsWindowDetector();
        }
        return excludedProcessId -> Optional.empty();
    }
}
