package escoria.toolkit;

import java.awt.event.KeyEvent;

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
    void validatesKeyCodesCombosAndNullText() {
        assertThrows(IllegalArgumentException.class, () -> DesktopInput.validateKeyCode(0));
        assertThrows(IllegalArgumentException.class, () -> DesktopInput.validateKeyCode(KeyEvent.VK_UNDEFINED));
        assertThrows(IllegalArgumentException.class, () -> DesktopInput.validateKeyCombo());
        assertThrows(IllegalArgumentException.class, () -> DesktopInput.validateKeyCombo(KeyEvent.VK_CONTROL, 0));
        assertThrows(NullPointerException.class, () -> DesktopInput.typeText(null));
    }
}
