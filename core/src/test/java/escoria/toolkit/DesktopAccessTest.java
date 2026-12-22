package escoria.toolkit;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void findExactUsesTheFullTemplateAndReturnsScreenCoordinates() {
        var image = new BufferedImage(6, 4, BufferedImage.TYPE_INT_RGB);
        var template = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        int[] pattern = {0xff123456, 0xffabcdef, 0xff112233, 0xff445566};
        template.setRGB(0, 0, 2, 2, pattern, 0, 2);
        // A matching corner is insufficient. The real match touches the right and bottom edges.
        image.setRGB(0, 0, pattern[0]);
        image.setRGB(4, 2, 2, 2, pattern, 0, 2);
        var capture = new DesktopAccess.Capture(null, -20, 50, image);

        assertEquals(new Rectangle(-16, 52, 2, 2), capture.findExact(template).orElseThrow());
        image.setRGB(5, 3, 0xff445567);
        assertTrue(capture.findExact(template).isEmpty());
        assertTrue(capture.findExact(new BufferedImage(7, 4, BufferedImage.TYPE_INT_RGB)).isEmpty());
    }
}
