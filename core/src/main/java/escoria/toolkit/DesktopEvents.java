package escoria.toolkit;

import java.io.IOException;
import java.util.Set;
import java.util.function.Consumer;

/**
 * An independently owned, demand-driven subscription to native desktop observations.
 * Close the instance to release its registrations. A message pump is only active while
 * registrations exist, and callbacks receive ordinary Java values outside the native pump.
 */
public interface DesktopEvents extends AutoCloseable {

    enum Modifier { CTRL, ALT, SHIFT, META }

    /** Foreground window identity and the title and process name observed with it. */
    record WindowSnapshot(Long windowHandle, Long processId, String windowTitle, String processName) {}

    /** Creates the platform implementation. Unsupported systems report registration failures. */
    static DesktopEvents platformDefault() {
        return WindowsDesktop.isSupported() ? new WindowsDesktopEvents() : new Unsupported();
    }

    /**
     * Registers a global shortcut. The key is a canonical label such as A, F12, Enter, or PageUp;
     * the platform validates the combination. Returns the ID used to unregister it.
     */
    int registerHotkey(Set<Modifier> modifiers, String key, String label, Runnable onPressed) throws IOException;

    /**
     * Registers a shortcut that also supplies the foreground origin observed when the native
     * shortcut is received. A null origin means the platform could not identify the window.
     * Callers can later recover accessible text with {@link DesktopSelection#fromOrigin}.
     */
    default int registerHotkeyWithOrigin(Set<Modifier> modifiers, String key, String label,
                                         Consumer<DesktopSelection.Origin> onPressed) throws IOException {
        return registerHotkey(modifiers, key, label, () -> onPressed.accept(null));
    }

    /** Removes this registration. A callback already executing may finish. */
    void unregisterHotkey(int id);
    /** Receives changed, nonempty clipboard text while the listener is registered. */
    void addClipboardListener(Consumer<String> listener) throws IOException;
    void removeClipboardListener(Consumer<String> listener);
    /** Receives observed foreground window changes while the listener is registered. */
    void addWindowFocusListener(Consumer<WindowSnapshot> listener) throws IOException;
    void removeWindowFocusListener(Consumer<WindowSnapshot> listener);
    boolean isActive();

    @Override
    void close();

    final class Unsupported implements DesktopEvents {
        private static final String OS_NAME = System.getProperty("os.name", "this OS");

        @Override
        public int registerHotkey(Set<Modifier> modifiers, String key, String label, Runnable onPressed) throws IOException {
            throw new IOException("Global hotkeys are not implemented for " + OS_NAME + ".");
        }

        @Override
        public void unregisterHotkey(int id) {}

        @Override
        public void addClipboardListener(Consumer<String> listener) throws IOException {
            throw new IOException("Clipboard notifications are not implemented for " + OS_NAME + ".");
        }

        @Override
        public void removeClipboardListener(Consumer<String> listener) {}

        @Override
        public void addWindowFocusListener(Consumer<WindowSnapshot> listener) throws IOException {
            throw new IOException("Foreground window notifications are not implemented for " + OS_NAME + ".");
        }

        @Override
        public void removeWindowFocusListener(Consumer<WindowSnapshot> listener) {}

        @Override
        public boolean isActive() { return false; }

        @Override
        public void close() {}
    }
}
