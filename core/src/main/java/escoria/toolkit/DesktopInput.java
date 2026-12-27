package escoria.toolkit;

import java.awt.AWTException;
import java.awt.GraphicsEnvironment;
import java.awt.Robot;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.Map;
import java.util.Objects;

/**
 * Thin desktop pointer and keyboard helper for Routines performing visual desktop interaction.
 *
 * <p>Pointer coordinates follow AWT logical screen coordinates (matching {@link DesktopAccess.Capture}).
 * On Windows, {@link #typeText(String)} uses Win32 {@code SendInput(KEYEVENTF_UNICODE)} for
 * layout-independent Unicode typing. Call from background threads, never on the AWT/JavaFX UI thread.
 */
public final class DesktopInput {

    private static final int DEFAULT_ACTION_DELAY_MS = 25;

    private static final Map<Character, Integer> SHIFTED_US_ASCII = Map.ofEntries(
        Map.entry('!', KeyEvent.VK_1),
        Map.entry('@', KeyEvent.VK_2),
        Map.entry('#', KeyEvent.VK_3),
        Map.entry('$', KeyEvent.VK_4),
        Map.entry('%', KeyEvent.VK_5),
        Map.entry('^', KeyEvent.VK_6),
        Map.entry('&', KeyEvent.VK_7),
        Map.entry('*', KeyEvent.VK_8),
        Map.entry('(', KeyEvent.VK_9),
        Map.entry(')', KeyEvent.VK_0),
        Map.entry('_', KeyEvent.VK_MINUS),
        Map.entry('+', KeyEvent.VK_EQUALS),
        Map.entry('{', KeyEvent.VK_OPEN_BRACKET),
        Map.entry('}', KeyEvent.VK_CLOSE_BRACKET),
        Map.entry('|', KeyEvent.VK_BACK_SLASH),
        Map.entry(':', KeyEvent.VK_SEMICOLON),
        Map.entry('"', KeyEvent.VK_QUOTE),
        Map.entry('<', KeyEvent.VK_COMMA),
        Map.entry('>', KeyEvent.VK_PERIOD),
        Map.entry('?', KeyEvent.VK_SLASH),
        Map.entry('~', KeyEvent.VK_BACK_QUOTE)
    );

    private final Robot robot;

    DesktopInput(Robot robot) {
        this.robot = Objects.requireNonNull(robot, "robot");
        this.robot.setAutoDelay(DEFAULT_ACTION_DELAY_MS);
    }

    /** Creates a {@code DesktopInput} bound to the interactive desktop. */
    public static DesktopInput create() throws AWTException {
        if (GraphicsEnvironment.isHeadless()) {
            throw new AWTException("Desktop input requires an interactive desktop.");
        }
        return new DesktopInput(new Robot());
    }

    /** Moves the pointer to the given AWT logical screen coordinates. */
    public void moveTo(int screenX, int screenY) {
        robot.mouseMove(screenX, screenY);
    }

    /** Moves the pointer to {@code (screenX, screenY)} and performs a primary mouse click. */
    public void click(int screenX, int screenY) {
        robot.mouseMove(screenX, screenY);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        try {
            // Release guaranteed even if delayed or interrupted.
        } finally {
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        }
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
        try {
            // Release guaranteed.
        } finally {
            robot.mouseRelease(InputEvent.BUTTON3_DOWN_MASK);
        }
    }

    /** Scrolls the mouse wheel by {@code notches} (positive scrolls down, negative scrolls up). */
    public void scroll(int notches) {
        robot.mouseWheel(notches);
    }

    /** Presses and releases a single AWT {@link KeyEvent} virtual key code. */
    public void pressKey(int keyCode) {
        robot.keyPress(keyCode);
        try {
            // Release guaranteed.
        } finally {
            robot.keyRelease(keyCode);
        }
    }

    /**
     * Presses all given key codes in order, then releases every pressed key in reverse order
     * (guaranteed in {@code finally} so a bad key code never leaves OS modifiers stuck down).
     */
    public void pressShortcut(int... keyCodes) {
        Objects.requireNonNull(keyCodes, "keyCodes");
        int pressed = 0;
        try {
            for (int code : keyCodes) {
                robot.keyPress(code);
                pressed++;
            }
        } finally {
            for (int i = pressed - 1; i >= 0; i--) {
                robot.keyRelease(keyCodes[i]);
            }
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
        Integer shifted = SHIFTED_US_ASCII.get(c);
        if (shifted != null) {
            pressShortcut(KeyEvent.VK_SHIFT, shifted);
            return;
        }
        boolean upper = Character.isUpperCase(c);
        int keyCode = KeyEvent.getExtendedKeyCodeForChar(upper ? Character.toLowerCase(c) : c);
        if (keyCode == KeyEvent.VK_UNDEFINED) {
            throw new IllegalArgumentException("Cannot type character without key code: '" + c + "'");
        }
        if (upper) {
            pressShortcut(KeyEvent.VK_SHIFT, keyCode);
        } else {
            pressKey(keyCode);
        }
    }
}
