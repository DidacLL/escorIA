package escoria.toolkit;

import java.awt.AWTException;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;

/**
 * Optional AWT capture helpers that retain the screen and coordinate origin of the captured image.
 * Pointer input and clipboard access remain directly available through ordinary AWT APIs.
 */
public final class DesktopAccess {

    private DesktopAccess() {}

    /** A capture with its device and the origin of its pixels in that device's AWT coordinate system. */
    public record Capture(GraphicsDevice screen, int x, int y, BufferedImage image) {}

    /**
     * Captures a region on the given screen at AWT coordinate resolution, clipping it to that screen.
     * The returned origin accounts for clipping. Run the capture outside the AWT event dispatch thread.
     */
    public static Capture capture(GraphicsDevice screen, Rectangle region) throws AWTException {
        Rectangle bounds = captureBounds(screen.getDefaultConfiguration().getBounds(), region);
        var image = new Robot(screen).createScreenCapture(bounds);
        return new Capture(screen, bounds.x, bounds.y, image);
    }

    /** Captures a region centered at the current pointer position, clipped to the pointer's screen. */
    public static Capture captureAroundPointer(int width, int height) throws AWTException {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Capture width and height must be positive.");
        }
        if (GraphicsEnvironment.isHeadless()) {
            throw new AWTException("Screen capture requires an interactive desktop.");
        }
        var pointer = MouseInfo.getPointerInfo();
        if (pointer == null) {
            throw new AWTException("No pointer position is available.");
        }
        Point location = pointer.getLocation();
        return capture(pointer.getDevice(),
            new Rectangle(location.x - width / 2, location.y - height / 2, width, height));
    }

    static Rectangle captureBounds(Rectangle screen, Rectangle region) {
        Rectangle clipped = screen.intersection(region);
        if (clipped.isEmpty()) {
            throw new IllegalArgumentException("The capture region must cover part of the selected screen.");
        }
        return clipped;
    }
}
