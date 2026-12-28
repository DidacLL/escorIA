package escoria.core;

import java.io.IOException;

/**
 * OS-agnostic contract for demand-driven native desktop trigger monitoring (global hotkeys,
 * clipboard changes, and foreground window focus changes).
 *
 * <p>Implementations must remain idle (zero background threads and zero OS hooks) until at least
 * one trigger registers, attach each hook type lazily, and tear down native resources once no
 * listeners remain.
 */
interface DesktopTriggerMonitor extends AutoCloseable {

    int registerHotkey(HotkeyTrigger.KeyChord chord, Runnable onPressed) throws IOException;

    void unregisterHotkey(int id);

    void addClipboardListener(ClipboardTrigger listener) throws IOException;

    void removeClipboardListener(ClipboardTrigger listener);

    void addWindowFocusListener(WindowFocusTrigger listener) throws IOException;

    void removeWindowFocusListener(WindowFocusTrigger listener);

    /** Returns {@code true} only while native monitoring resources are actively running. */
    boolean isActive();

    @Override
    void close();

    /** Selects the platform-specific implementation for the current operating system. */
    static DesktopTriggerMonitor platformDefault() {
        if (WindowsTriggerMonitor.isSupported()) {
            return new WindowsTriggerMonitor();
        }
        return new Unsupported();
    }

    final class Unsupported implements DesktopTriggerMonitor {
        private static final String OS_NAME = System.getProperty("os.name", "this OS");

        @Override
        public int registerHotkey(HotkeyTrigger.KeyChord chord, Runnable onPressed) throws IOException {
            throw new IOException("Global hotkey triggers are not yet implemented for " + OS_NAME + ".");
        }

        @Override
        public void unregisterHotkey(int id) {}

        @Override
        public void addClipboardListener(ClipboardTrigger listener) throws IOException {
            throw new IOException("Clipboard triggers are not yet implemented for " + OS_NAME + ".");
        }

        @Override
        public void removeClipboardListener(ClipboardTrigger listener) {}

        @Override
        public void addWindowFocusListener(WindowFocusTrigger listener) throws IOException {
            throw new IOException("Active window triggers are not yet implemented for " + OS_NAME + ".");
        }

        @Override
        public void removeWindowFocusListener(WindowFocusTrigger listener) {}

        @Override
        public boolean isActive() {
            return false;
        }

        @Override
        public void close() {}
    }
}
