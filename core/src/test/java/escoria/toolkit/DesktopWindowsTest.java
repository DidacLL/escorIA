package escoria.toolkit;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DesktopWindowsTest {

    @Test
    void windowBoundsContainsChecksHalfOpenBounds() {
        var bounds = new DesktopWindows.WindowBounds(100, 200, 300, 150);
        assertTrue(bounds.contains(100, 200));
        assertTrue(bounds.contains(399, 349));
        assertFalse(bounds.contains(99, 200));
        assertFalse(bounds.contains(400, 200));
        assertFalse(bounds.contains(100, 350));
    }

    @Test
    void desktopWindowsHandlesInvalidHandlesAndEnumeratesSafely() throws Exception {
        assertTrue(DesktopWindows.boundsOf(0L).isEmpty());
        assertFalse(DesktopWindows.isVisible(0L));

        List<DesktopWindows.DesktopWindow> windows = DesktopWindows.listVisible();
        assertNotNull(windows);
        for (var w : windows) {
            assertTrue(w.bounds().width() > 0 && w.bounds().height() > 0);
        }

        DesktopWindows.foreground();
        DesktopWindows.atPoint(0, 0, ProcessHandle.current().pid());
    }

    @Test
    void windowsKeyboardInputStructMatchesWin64Size() {
        if (WindowsDesktop.isSupported()) {
            assertEquals(40L, WindowsKeyboard.inputStructSize());
        }
    }
}
