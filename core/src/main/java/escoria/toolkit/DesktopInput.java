package escoria.toolkit;

import java.awt.AWTException;
import java.awt.GraphicsEnvironment;
import java.awt.Robot;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.Objects;

/**
 * Thin desktop pointer and keyboard helper for Routines performing visual desktop interaction.
 *
 * <p>Uses {@link Robot} for pointer actions and key shortcuts, and Win32 {@code SendInput}
 * ({@code KEYEVENTF_UNICODE}) on Windows for layout-independent Unicode text typing.
 * Call from background threads, never on the AWT or JavaFX UI thread.
 */
public final class DesktopInput {

    private static final int DEFAULT_ACTION_DELAY_MS = 25;

    private final Robot robot;

    private DesktopInput(Robot robot) {
        this.robot = robot;
        this.robot.setAutoDelay(DEFAULT_ACTION_DELAY_MS);
    }

    /** Creates a {@code DesktopInput} bound to the interactive desktop. */
    public static DesktopInput create() throws AWTException {
        if (GraphicsEnvironment.isHeadless()) {
            throw new AWTException("Desktop input requires an interactive desktop.");
        }
        return new DesktopInput(new Robot());
    }

    /** Moves the pointer to the given screen coordinates. */
    public void moveTo(int screenX, int screenY) {
        robot.mouseMove(screenX, screenY);
    }

    /** Moves the pointer to {@code (screenX, screenY)} and performs a primary mouse click. */
    public void click(int screenX, int screenY) {
        robot.mouseMove(screenX, screenY);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
    }

    /** Moves the pointer to {@code (screenX, screenY)} and performs a double primary click. */
    public void doubleClick(int screenX, int screenY) {
        click(screenX, screenY);
        click(screenX, screenY);
    }

    /** Moves the pointer to {@code (screenX, screenY)} and performs a secondary (right) click. */
    public void rightClick(int screenX, int screenY) {
        robot.mouseMove(screenX, screenY);
        robot.mousePress(InputEvent.BUTTON3_DOWN_MASK);
        robot.mouseRelease(InputEvent.BUTTON3_DOWN_MASK);
    }

    /** Scrolls the mouse wheel by {@code notches} (positive scrolls down, negative scrolls up). */
    public void scroll(int notches) {
        robot.mouseWheel(notches);
    }

    /** Presses and releases a single AWT {@link KeyEvent} virtual key code. */
    public void pressKey(int keyCode) {
        robot.keyPress(keyCode);
        robot.keyRelease(keyCode);
    }

    /** Presses all given key codes in order, then releases them in reverse order (e.g. Ctrl+V). */
    public void pressShortcut(int... keyCodes) {
        Objects.requireNonNull(keyCodes, "keyCodes");
        for (int code : keyCodes) {
            robot.keyPress(code);
        }
        for (int i = keyCodes.length - 1; i >= 0; i--) {
            robot.keyRelease(keyCodes[i]);
        }
    }

    /**
     * Types Unicode text into the focused control. On Windows, uses Win32 {@code SendInput}
     * ({@code KEYEVENTF_UNICODE}) so symbols and accented characters work on any keyboard layout.
     */
    public void typeText(String text) {
        Objects.requireNonNull(text, "text");
        if (WindowsDesktop.isSupported()) {
            WindowsKeyboard.typeText(text);
            return;
        }
        for (int i = 0; i < text.length(); i++) {
            typeCharFallback(text.charAt(i));
        }
    }

    /** Waits {@code millis} milliseconds on the Robot queue. */
    public void pause(int millis) {
        if (millis > 0) {
            robot.delay(millis);
        }
    }

    private void typeCharFallback(char c) {
        if (c == '\r') {
            return;
        }
        if (c == '\n') {
            pressKey(KeyEvent.VK_ENTER);
            return;
        }
        if (c == '\t') {
            pressKey(KeyEvent.VK_TAB);
            return;
        }
        boolean shift = Character.isUpperCase(c);
        int keyCode = KeyEvent.getExtendedKeyCodeForChar(c);
        if (keyCode == KeyEvent.VK_UNDEFINED) {
            throw new IllegalArgumentException("Cannot type character without key code: '" + c + "'");
        }
        if (shift) {
            robot.keyPress(KeyEvent.VK_SHIFT);
        }
        try {
            robot.keyPress(keyCode);
            robot.keyRelease(keyCode);
        } finally {
            if (shift) {
                robot.keyRelease(KeyEvent.VK_SHIFT);
            }
        }
    }
}
