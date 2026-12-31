package escoria.toolkit;

import java.awt.Point;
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

    @Test
    void diffRatioMeasuresPixelChangesWithOptionalTolerance() {
        var a = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
        var b = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 2; y++) {
            for (int x = 0; x < 4; x++) {
                a.setRGB(x, y, 0x102030);
                b.setRGB(x, y, 0x102030);
            }
        }
        var capA = new DesktopAccess.Capture(null, 0, 0, a);
        var capB = new DesktopAccess.Capture(null, 0, 0, b);
        assertEquals(0.0, capA.diffRatio(capB), 1e-9);

        // Change 2 of 8 pixels: one slightly (+2), one significantly (+50).
        b.setRGB(0, 0, 0x122030);
        b.setRGB(1, 0, 0x422030);
        assertEquals(0.25, capA.diffRatio(capB), 1e-9);
        assertEquals(0.125, capA.diffRatio(capB, 5), 1e-9);

        // Different dimensions yield 1.0.
        var smaller = new DesktopAccess.Capture(null, 0, 0, new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB));
        assertEquals(1.0, capA.diffRatio(smaller), 1e-9);

        assertThrows(IllegalArgumentException.class, () -> capA.diffRatio(capB, -1));
        assertThrows(IllegalArgumentException.class, () -> capA.diffRatio(capB, 256));
    }

    @Test
    void screenMetricsMapsHiDpiPhysicalCoordinatesToLogicalBounds() {
        var metrics = new DesktopAccess.ScreenMetrics(new Rectangle(0, 0, 1280, 720), 1.5, 1.5);
        assertEquals(new Rectangle(0, 0, 1920, 1080), metrics.physicalBounds());
        assertEquals(new Rectangle(100, 200, 400, 200),
            metrics.toLogical(new Rectangle(150, 300, 600, 300)));
        assertEquals(new Point(640, 360), metrics.toLogical(new Point(960, 540)));
    }

    @Test
    void scaledSecondaryMonitorRetainsItsAbsoluteOriginAndCoversFractionalEdges() {
        var metrics = new DesktopAccess.ScreenMetrics(new Rectangle(-1920, 0, 1280, 720), 1.5, 1.5);
        assertEquals(new Rectangle(-1920, 0, 1920, 1080), metrics.physicalBounds());
        assertEquals(new Point(-1820, 200), metrics.toLogical(new Point(-1770, 300)));
        assertEquals(new Point(-641, 719), metrics.toLogical(new Point(-1, 1079)));
        assertEquals(new Rectangle(-1920, 0, 2, 2), metrics.toLogical(new Rectangle(-1919, 1, 1, 1)));
    }
}
