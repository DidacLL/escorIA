package escoria.toolkit;

import java.util.Optional;

/** Samples the physical mouse buttons on the current desktop. */
public interface MouseButtons {

    enum Button { LEFT, RIGHT, MIDDLE, X1, X2 }

    /** Returns the implementation for this system, if available. */
    static Optional<MouseButtons> system() {
        return WindowsDesktop.isSupported() ? Optional.of(WindowsDesktop.INSTANCE) : Optional.empty();
    }

    /**
     * Returns whether the desktop reports the button down now. A press and release between samples
     * can be missed. The Windows implementation reports false when the desktop is inaccessible.
     */
    boolean isDown(Button button);
}
