package escoria.toolkit;

import java.awt.event.KeyEvent;
import java.lang.foreign.Arena;
import java.lang.foreign.ValueLayout;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DesktopInputTest {

    @Test
    void mapsPrintableAsciiCharactersAndWhitespace() {
        var lower = DesktopInput.mapAsciiChar('a');
        assertEquals(KeyEvent.VK_A, lower.keyCode());
        assertFalse(lower.shift());

        var upper = DesktopInput.mapAsciiChar('Z');
        assertEquals(KeyEvent.VK_Z, upper.keyCode());
        assertTrue(upper.shift());

        var bang = DesktopInput.mapAsciiChar('!');
        assertEquals(KeyEvent.VK_1, bang.keyCode());
        assertTrue(bang.shift());

        var newline = DesktopInput.mapAsciiChar('\n');
        assertEquals(KeyEvent.VK_ENTER, newline.keyCode());
        assertFalse(newline.shift());

        assertThrows(IllegalArgumentException.class, () -> DesktopInput.mapAsciiChar('\u0007'));
        assertThrows(IllegalArgumentException.class, () -> DesktopInput.mapAsciiChar('ñ'));
    }

    @Test
    void validatesKeyCodesCombosAndText() {
        assertThrows(IllegalArgumentException.class, () -> DesktopInput.validateKeyCode(0));
        assertThrows(IllegalArgumentException.class, () -> DesktopInput.validateKeyCode(KeyEvent.VK_UNDEFINED));
        assertThrows(IllegalArgumentException.class, () -> DesktopInput.validateKeyCombo());
        assertThrows(IllegalArgumentException.class, () -> DesktopInput.validateKeyCombo(KeyEvent.VK_CONTROL, 0));
        assertThrows(NullPointerException.class, () -> DesktopInput.typeText(null));
        assertThrows(IllegalArgumentException.class, () -> DesktopInput.typeText("bad\u0007bell"));
        assertThrows(IllegalArgumentException.class, () -> WindowsDesktop.validateText("bad\u0000nul"));
        assertThrows(IllegalArgumentException.class, () -> WindowsDesktop.validateText("\uD83D"));
        assertThrows(IllegalArgumentException.class, () -> WindowsDesktop.validateText("\uDE00"));
        assertThrows(IllegalArgumentException.class, () -> WindowsDesktop.validateText("\uD83Da"));
    }

    @Test
    void encodesWindowsUnicodeAndControlKeyInputs() {
        long expectedSize = ValueLayout.ADDRESS.byteSize() == 8 ? 40L : 28L;
        long expectedPayloadOffset = ValueLayout.ADDRESS.byteSize() == 8 ? 8L : 4L;
        assertEquals(expectedSize, WindowsDesktop.INPUT_LAYOUT.byteSize());
        assertEquals(expectedPayloadOffset, WindowsDesktop.INPUT_PAYLOAD_OFFSET);

        String sample = "ñ€\t\n😀";
        try (var arena = Arena.ofConfined()) {
            var inputs = WindowsDesktop.encodeTextInputs(arena, sample);
            long stride = WindowsDesktop.INPUT_LAYOUT.byteSize();
            long payload = WindowsDesktop.INPUT_PAYLOAD_OFFSET;
            assertEquals((long) sample.length() * 2L * stride, inputs.byteSize());

            // 'ñ' -> KEYEVENTF_UNICODE with UTF-16 scan code 0x00F1
            assertKey(inputs, 0, stride, payload, (short) 0, (short) 'ñ', WindowsDesktop.KEYEVENTF_UNICODE);
            assertKey(inputs, 1, stride, payload, (short) 0, (short) 'ñ',
                WindowsDesktop.KEYEVENTF_UNICODE | WindowsDesktop.KEYEVENTF_KEYUP);

            // '€' -> KEYEVENTF_UNICODE with UTF-16 scan code 0x20AC
            assertKey(inputs, 2, stride, payload, (short) 0, (short) '€', WindowsDesktop.KEYEVENTF_UNICODE);
            assertKey(inputs, 3, stride, payload, (short) 0, (short) '€',
                WindowsDesktop.KEYEVENTF_UNICODE | WindowsDesktop.KEYEVENTF_KEYUP);

            // '\t' -> virtual key VK_TAB
            assertKey(inputs, 4, stride, payload, WindowsDesktop.VK_TAB, (short) 0, 0);
            assertKey(inputs, 5, stride, payload, WindowsDesktop.VK_TAB, (short) 0, WindowsDesktop.KEYEVENTF_KEYUP);

            // '\n' -> virtual key VK_RETURN
            assertKey(inputs, 6, stride, payload, WindowsDesktop.VK_RETURN, (short) 0, 0);
            assertKey(inputs, 7, stride, payload, WindowsDesktop.VK_RETURN, (short) 0, WindowsDesktop.KEYEVENTF_KEYUP);

            // '😀' -> high surrogate then low surrogate UTF-16 code units
            char high = sample.charAt(4);
            char low = sample.charAt(5);
            assertKey(inputs, 8, stride, payload, (short) 0, (short) high, WindowsDesktop.KEYEVENTF_UNICODE);
            assertKey(inputs, 9, stride, payload, (short) 0, (short) high,
                WindowsDesktop.KEYEVENTF_UNICODE | WindowsDesktop.KEYEVENTF_KEYUP);
            assertKey(inputs, 10, stride, payload, (short) 0, (short) low, WindowsDesktop.KEYEVENTF_UNICODE);
            assertKey(inputs, 11, stride, payload, (short) 0, (short) low,
                WindowsDesktop.KEYEVENTF_UNICODE | WindowsDesktop.KEYEVENTF_KEYUP);
        }
    }

    private static void assertKey(java.lang.foreign.MemorySegment inputs, int index, long stride, long payload,
                                  short expectedVk, short expectedScan, int expectedFlags) {
        var entry = inputs.asSlice(index * stride, stride);
        assertEquals(WindowsDesktop.INPUT_KEYBOARD, entry.get(ValueLayout.JAVA_INT, 0));
        assertEquals(expectedVk, entry.get(ValueLayout.JAVA_SHORT, payload));
        assertEquals(expectedScan, entry.get(ValueLayout.JAVA_SHORT, payload + Short.BYTES));
        assertEquals(expectedFlags, entry.get(ValueLayout.JAVA_INT, payload + 2L * Short.BYTES));
    }
}
