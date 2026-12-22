package escoria.toolkit;

import java.awt.Rectangle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DesktopAccessTest {

    @Test
    void captureClipsOnANegativeOriginScreen() {
        var screen = new Rectangle(-1920, -180, 1920, 1080);
        var requested = new Rectangle(-32, -210, 64, 64);

        assertEquals(new Rectangle(-32, -180, 32, 34), DesktopAccess.captureBounds(screen, requested));
    }

    @Test
    void captureRejectsEmptyAndOffScreenRegions() {
        var screen = new Rectangle(0, 0, 1920, 1080);

        assertThrows(IllegalArgumentException.class,
            () -> DesktopAccess.captureBounds(screen, new Rectangle(0, 0, 0, 10)));
        assertThrows(IllegalArgumentException.class,
            () -> DesktopAccess.captureBounds(screen, new Rectangle(1920, 0, 10, 10)));
    }
}
