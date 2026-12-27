package escoria.toolkit;

import java.awt.EventQueue;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.event.KeyEvent;
import java.awt.geom.AffineTransform;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.swing.JFrame;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
    void physicalToLogicalConvertsAcrossDpiScales() {
        var physical = new Rectangle(150, 300, 600, 450);

        assertEquals(new Rectangle(150, 300, 600, 450),
            DesktopAccess.physicalToLogical(physical, AffineTransform.getScaleInstance(1.0, 1.0)));
        assertEquals(new Rectangle(120, 240, 480, 360),
            DesktopAccess.physicalToLogical(physical, AffineTransform.getScaleInstance(1.25, 1.25)));
        assertEquals(new Rectangle(100, 200, 400, 300),
            DesktopAccess.physicalToLogical(physical, AffineTransform.getScaleInstance(1.5, 1.5)));
        assertEquals(new Rectangle(75, 150, 300, 225),
            DesktopAccess.physicalToLogical(physical, AffineTransform.getScaleInstance(2.0, 2.0)));
    }

    @Test
    void desktopWindowsTracksRealWindowVisibilityMinimizedStateAndCapture() throws Exception {
        assertTrue(DesktopWindows.boundsOf(0L).isEmpty());
        assertFalse(DesktopWindows.isVisible(0L));

        if (!WindowsDesktop.isSupported() || GraphicsEnvironment.isHeadless()) {
            return;
        }

        String uniqueTitle = "escorIA-WindowTest-" + UUID.randomUUID();
        JFrame[] holder = new JFrame[1];
        EventQueue.invokeAndWait(() -> {
            var frame = new JFrame(uniqueTitle);
            frame.setSize(280, 180);
            frame.setLocation(120, 120);
            frame.setVisible(true);
            holder[0] = frame;
        });

        try {
            DesktopWindows.DesktopWindow found = waitForWindow(uniqueTitle);
            assertNotNull(found, "Expected test window to appear in DesktopWindows.listVisible()");
            assertTrue(DesktopWindows.isVisible(found.handle()));
            assertTrue(DesktopWindows.boundsOf(found.handle()).isPresent());
            assertTrue(found.bounds().width() > 0 && found.bounds().height() > 0);

            // Exercise the FFM POINT_LAYOUT WindowFromPoint downcall at the visible window's center.
            int centerX = found.bounds().x() + found.bounds().width() / 2;
            int centerY = found.bounds().y() + found.bounds().height() / 2;
            var hit = DesktopWindows.atPoint(centerX, centerY, -1);
            assertTrue(hit.isPresent(), "Expected DesktopWindows.atPoint to locate a visible window at JFrame center");

            var capture = DesktopAccess.captureWindow(found.handle());
            assertTrue(capture.isPresent(), "Expected captureWindow to succeed for visible test window");
            assertTrue(capture.get().image().getWidth() > 0 && capture.get().image().getHeight() > 0);

            // Minimize -> isVisible must become false and boundsOf must become empty (never -32000).
            EventQueue.invokeAndWait(() -> holder[0].setState(Frame.ICONIFIED));
            long deadline = System.currentTimeMillis() + 3000L;
            while (System.currentTimeMillis() < deadline && DesktopWindows.isVisible(found.handle())) {
                Thread.sleep(30);
            }
            assertFalse(DesktopWindows.isVisible(found.handle()));
            assertTrue(DesktopWindows.boundsOf(found.handle()).isEmpty());
        } finally {
            EventQueue.invokeAndWait(() -> holder[0].dispose());
        }
    }

    @Test
    void windowsKeyboardMatchesWin64StructAndIgnoresEmptyInput() {
        if (WindowsDesktop.isSupported()) {
            assertEquals(40L, WindowsKeyboard.inputStructSize());
            WindowsKeyboard.typeText("");
            WindowsKeyboard.typeText("\r");
        }
    }

    @Test
    void desktopInputReleasesPressedModifiersWhenLaterKeyFails() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        var released = new ArrayList<Integer>();
        Robot trackingRobot = new Robot() {
            @Override
            public synchronized void keyPress(int keycode) {
                if (keycode == KeyEvent.VK_UNDEFINED) {
                    throw new IllegalArgumentException("Invalid key code");
                }
            }

            @Override
            public synchronized void keyRelease(int keycode) {
                released.add(keycode);
            }
        };
        var input = new DesktopInput(trackingRobot);
        assertThrows(IllegalArgumentException.class,
            () -> input.pressShortcut(KeyEvent.VK_CONTROL, KeyEvent.VK_SHIFT, KeyEvent.VK_UNDEFINED));
        assertEquals(List.of(KeyEvent.VK_SHIFT, KeyEvent.VK_CONTROL), released);
    }

    private static DesktopWindows.DesktopWindow waitForWindow(String title) throws Exception {
        long deadline = System.currentTimeMillis() + 4000L;
        while (System.currentTimeMillis() < deadline) {
            List<DesktopWindows.DesktopWindow> windows = DesktopWindows.listVisible();
            for (var w : windows) {
                if (title.equals(w.title())) {
                    return w;
                }
            }
            Thread.sleep(40);
        }
        return null;
    }
}
