package escoria.toolkit;

import java.awt.AWTException;
import java.awt.EventQueue;
import java.awt.GraphicsEnvironment;
import java.awt.Robot;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.Objects;

/**
 * Optional AWT desktop pointer and keyboard input helpers for UI-interaction Operations and
 * Routines.
 *
 * <p>All methods require an interactive desktop, reject invocation on the AWT event dispatch
 * thread, and guarantee balanced key/button release even if an action fails midway.
 */
public final class DesktopInput {

    private static final int DEFAULT_CLICK_HOLD_MS = 25;
    private static final int DEFAULT_DOUBLE_CLICK_GAP_MS = 60;
    private static final int DEFAULT_KEY_HOLD_MS = 15;

    private DesktopInput() {}

    /** Moves the desktop pointer to the given AWT screen coordinates. */
    public static void moveMouse(int x, int y) throws AWTException {
        Robot robot = createRobot();
        robot.mouseMove(x, y);
    }

    /** Moves to {@code (x, y)} and performs a left mouse click. */
    public static void click(int x, int y) throws AWTException {
        clickButton(x, y, InputEvent.BUTTON1_DOWN_MASK, 1);
    }

    /** Moves to {@code (x, y)} and performs a left double-click. */
    public static void doubleClick(int x, int y) throws AWTException {
        clickButton(x, y, InputEvent.BUTTON1_DOWN_MASK, 2);
    }

    /** Moves to {@code (x, y)} and performs a right mouse click. */
    public static void rightClick(int x, int y) throws AWTException {
        clickButton(x, y, InputEvent.BUTTON3_DOWN_MASK, 1);
    }

    /** Scrolls the mouse wheel by {@code wheelNotches} (negative up, positive down). */
    public static void mouseWheel(int wheelNotches) throws AWTException {
        Robot robot = createRobot();
        robot.mouseWheel(wheelNotches);
    }

    /** Presses and releases a single {@link KeyEvent} virtual key code (e.g. {@link KeyEvent#VK_ENTER}). */
    public static void keyPress(int keyCode) throws AWTException {
        validateKeyCode(keyCode);
        Robot robot = createRobot();
        robot.keyPress(keyCode);
        try {
            robot.delay(DEFAULT_KEY_HOLD_MS);
        } finally {
            robot.keyRelease(keyCode);
        }
    }

    /**
     * Presses all {@code keyCodes} in order (e.g. {@code VK_CONTROL, VK_C}) and releases them
     * in reverse order. Any keys already pressed are always released in a {@code finally} block.
     */
    public static void keyCombo(int... keyCodes) throws AWTException {
        validateKeyCombo(keyCodes);
        Robot robot = createRobot();
        int pressedCount = 0;
        try {
            for (int keyCode : keyCodes) {
                robot.keyPress(keyCode);
                pressedCount++;
                robot.delay(DEFAULT_KEY_HOLD_MS);
            }
        } finally {
            for (int i = pressedCount - 1; i >= 0; i--) {
                robot.keyRelease(keyCodes[i]);
            }
        }
    }

    /**
     * Types text, tabs and newlines into the focused application. Windows uses native Unicode
     * keyboard input independently of the active keyboard layout. Other platforms support
     * printable ASCII with the US-layout AWT key mapping.
     */
    public static void typeText(String text) throws AWTException {
        Objects.requireNonNull(text, "Text to type must not be null.");
        if (text.isEmpty()) {
            return;
        }
        text = text.replace("\r\n", "\n");
        if (WindowsDesktop.isSupported()) {
            WindowsDesktop.validateText(text);
            requireInteractiveDesktop();
            WindowsDesktop.INSTANCE.typeText(text);
            return;
        }
        // Validate every character up front so we never type half a string before failing.
        KeyStrokeSpec[] specs = new KeyStrokeSpec[text.length()];
        for (int i = 0; i < text.length(); i++) {
            specs[i] = mapAsciiChar(text.charAt(i));
        }
        Robot robot = createRobot();
        for (KeyStrokeSpec spec : specs) {
            if (Thread.currentThread().isInterrupted()) {
                throw new java.util.concurrent.CancellationException("Desktop typing interrupted.");
            }
            if (spec.shift()) {
                robot.keyPress(KeyEvent.VK_SHIFT);
            }
            try {
                robot.keyPress(spec.keyCode());
                try {
                    robot.delay(DEFAULT_KEY_HOLD_MS);
                } finally {
                    robot.keyRelease(spec.keyCode());
                }
            } finally {
                if (spec.shift()) {
                    robot.keyRelease(KeyEvent.VK_SHIFT);
                }
            }
        }
    }

    private static void clickButton(int x, int y, int buttonMask, int clicks) throws AWTException {
        Robot robot = createRobot();
        robot.mouseMove(x, y);
        for (int i = 0; i < clicks; i++) {
            robot.mousePress(buttonMask);
            try {
                robot.delay(DEFAULT_CLICK_HOLD_MS);
            } finally {
                robot.mouseRelease(buttonMask);
            }
            if (i + 1 < clicks) {
                robot.delay(DEFAULT_DOUBLE_CLICK_GAP_MS);
            }
        }
    }

    private static Robot createRobot() throws AWTException {
        requireInteractiveDesktop();
        return new Robot();
    }

    private static void requireInteractiveDesktop() throws AWTException {
        if (EventQueue.isDispatchThread()) {
            throw new IllegalStateException("Call DesktopInput off the AWT event dispatch thread.");
        }
        if (GraphicsEnvironment.isHeadless()) {
            throw new AWTException("Desktop input requires an interactive desktop.");
        }
    }

    static void validateKeyCode(int keyCode) {
        if (keyCode <= 0 || keyCode == KeyEvent.VK_UNDEFINED) {
            throw new IllegalArgumentException("Invalid KeyEvent keyCode: " + keyCode);
        }
    }

    static void validateKeyCombo(int... keyCodes) {
        if (keyCodes == null || keyCodes.length == 0) {
            throw new IllegalArgumentException("At least one key code is required.");
        }
        for (int keyCode : keyCodes) {
            validateKeyCode(keyCode);
        }
    }

    record KeyStrokeSpec(int keyCode, boolean shift) {}

    static KeyStrokeSpec mapAsciiChar(char c) {
        if (c >= 'a' && c <= 'z') {
            return new KeyStrokeSpec(KeyEvent.VK_A + (c - 'a'), false);
        }
        if (c >= 'A' && c <= 'Z') {
            return new KeyStrokeSpec(KeyEvent.VK_A + (c - 'A'), true);
        }
        if (c >= '0' && c <= '9') {
            return new KeyStrokeSpec(KeyEvent.VK_0 + (c - '0'), false);
        }
        return switch (c) {
            case ' ' -> new KeyStrokeSpec(KeyEvent.VK_SPACE, false);
            case '\n', '\r' -> new KeyStrokeSpec(KeyEvent.VK_ENTER, false);
            case '\t' -> new KeyStrokeSpec(KeyEvent.VK_TAB, false);
            case '-' -> new KeyStrokeSpec(KeyEvent.VK_MINUS, false);
            case '_' -> new KeyStrokeSpec(KeyEvent.VK_MINUS, true);
            case '=' -> new KeyStrokeSpec(KeyEvent.VK_EQUALS, false);
            case '+' -> new KeyStrokeSpec(KeyEvent.VK_EQUALS, true);
            case '[' -> new KeyStrokeSpec(KeyEvent.VK_OPEN_BRACKET, false);
            case '{' -> new KeyStrokeSpec(KeyEvent.VK_OPEN_BRACKET, true);
            case ']' -> new KeyStrokeSpec(KeyEvent.VK_CLOSE_BRACKET, false);
            case '}' -> new KeyStrokeSpec(KeyEvent.VK_CLOSE_BRACKET, true);
            case '\\' -> new KeyStrokeSpec(KeyEvent.VK_BACK_SLASH, false);
            case '|' -> new KeyStrokeSpec(KeyEvent.VK_BACK_SLASH, true);
            case ';' -> new KeyStrokeSpec(KeyEvent.VK_SEMICOLON, false);
            case ':' -> new KeyStrokeSpec(KeyEvent.VK_SEMICOLON, true);
            case '\'' -> new KeyStrokeSpec(KeyEvent.VK_QUOTE, false);
            case '"' -> new KeyStrokeSpec(KeyEvent.VK_QUOTE, true);
            case ',' -> new KeyStrokeSpec(KeyEvent.VK_COMMA, false);
            case '<' -> new KeyStrokeSpec(KeyEvent.VK_COMMA, true);
            case '.' -> new KeyStrokeSpec(KeyEvent.VK_PERIOD, false);
            case '>' -> new KeyStrokeSpec(KeyEvent.VK_PERIOD, true);
            case '/' -> new KeyStrokeSpec(KeyEvent.VK_SLASH, false);
            case '?' -> new KeyStrokeSpec(KeyEvent.VK_SLASH, true);
            case '`' -> new KeyStrokeSpec(KeyEvent.VK_BACK_QUOTE, false);
            case '~' -> new KeyStrokeSpec(KeyEvent.VK_BACK_QUOTE, true);
            case '!' -> new KeyStrokeSpec(KeyEvent.VK_1, true);
            case '@' -> new KeyStrokeSpec(KeyEvent.VK_2, true);
            case '#' -> new KeyStrokeSpec(KeyEvent.VK_3, true);
            case '$' -> new KeyStrokeSpec(KeyEvent.VK_4, true);
            case '%' -> new KeyStrokeSpec(KeyEvent.VK_5, true);
            case '^' -> new KeyStrokeSpec(KeyEvent.VK_6, true);
            case '&' -> new KeyStrokeSpec(KeyEvent.VK_7, true);
            case '*' -> new KeyStrokeSpec(KeyEvent.VK_8, true);
            case '(' -> new KeyStrokeSpec(KeyEvent.VK_9, true);
            case ')' -> new KeyStrokeSpec(KeyEvent.VK_0, true);
            default -> throw new IllegalArgumentException(
                "Unsupported character for key-event typing: U+" + String.format("%04X", (int) c));
        };
    }
}
