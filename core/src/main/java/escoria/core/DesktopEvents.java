package escoria.core;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * OS-agnostic, demand-driven native desktop event subscription for Core's desktop triggers.
 * A platform pump runs only while at least one registration is active.
 */
interface DesktopEvents extends AutoCloseable {

    static DesktopEvents platformDefault() {
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            return new WindowsDesktopEvents();
        }
        return new Unsupported();
    }

    int registerHotkey(Set<HotkeyTrigger.Modifier> modifiers, String key, String label, Runnable onPressed)
        throws IOException;

    void unregisterHotkey(int id);

    void addClipboardListener(Consumer<String> listener) throws IOException;

    void removeClipboardListener(Consumer<String> listener);

    void addWindowFocusListener(Consumer<WindowFocusTrigger.WindowSnapshot> listener) throws IOException;

    void removeWindowFocusListener(Consumer<WindowFocusTrigger.WindowSnapshot> listener);

    boolean isActive();

    @Override
    void close();

    final class Unsupported implements DesktopEvents {
        private static final String OS_NAME = System.getProperty("os.name", "this OS");

        @Override
        public int registerHotkey(Set<HotkeyTrigger.Modifier> modifiers, String key, String label, Runnable onPressed)
            throws IOException {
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
        public void addWindowFocusListener(Consumer<WindowFocusTrigger.WindowSnapshot> listener) throws IOException {
            throw new IOException("Foreground window notifications are not implemented for " + OS_NAME + ".");
        }

        @Override
        public void removeWindowFocusListener(Consumer<WindowFocusTrigger.WindowSnapshot> listener) {}

        @Override
        public boolean isActive() { return false; }

        @Override
        public void close() {}
    }
}
