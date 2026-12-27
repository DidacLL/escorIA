package escoria.toolkit;

import java.awt.AWTException;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Arrays;
import java.util.Optional;

/**
 * Optional AWT capture helpers that retain the screen and coordinate origin of the captured image.
 * Pointer input and clipboard access remain directly available through ordinary AWT APIs.
 * Callers can sample physical button state through {@link MouseButtons} where available.
 */
public final class DesktopAccess {

    private DesktopAccess() {}

    /** A capture with its device and the origin of its pixels in that device's AWT coordinate system. */
    public record Capture(GraphicsDevice screen, int x, int y, BufferedImage image) {

        /**
         * Locates the first exact match, scanning left to right and top to bottom.
         * The template must be at the capture's resolution. The result uses the same screen
         * coordinates as the capture, so the caller can apply it directly to the selected device.
         */
        public Optional<Rectangle> findExact(BufferedImage template) {
            int width = image.getWidth();
            int height = image.getHeight();
            int templateWidth = template.getWidth();
            int templateHeight = template.getHeight();
            if (templateWidth > width || templateHeight > height) {
                return Optional.empty();
            }

            var pixels = image.getRGB(0, 0, width, height, null, 0, width);
            var target = template.getRGB(0, 0, templateWidth, templateHeight, null, 0, templateWidth);
            for (int row = 0; row <= height - templateHeight; row++) {
                for (int column = 0; column <= width - templateWidth; column++) {
                    int start = row * width + column;
                    if (pixels[start] == target[0]
                        && matches(pixels, width, start, target, templateWidth, templateHeight)) {
                        return Optional.of(new Rectangle(x + column, y + row, templateWidth, templateHeight));
                    }
                }
            }
            return Optional.empty();
        }

        private static boolean matches(int[] pixels, int stride, int start, int[] target, int width, int height) {
            for (int row = 0; row < height; row++) {
                int imageStart = start + row * stride;
                int targetStart = row * width;
                if (!Arrays.equals(pixels, imageStart, imageStart + width,
                    target, targetStart, targetStart + width)) {
                    return false;
                }
            }
            return true;
        }
    }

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

    /**
     * Captures the visible bounds of a specific desktop window handle, converting Win32 physical
     * pixel bounds into each screen's AWT logical coordinate space before clipping and capturing.
     */
    public static Optional<Capture> captureWindow(long windowHandle) throws IOException, AWTException {
        if (GraphicsEnvironment.isHeadless()) {
            throw new AWTException("Screen capture requires an interactive desktop.");
        }
        var boundsOpt = DesktopWindows.boundsOf(windowHandle);
        if (boundsOpt.isEmpty()) {
            return Optional.empty();
        }
        var b = boundsOpt.get();
        var physicalBounds = new Rectangle(b.x(), b.y(), b.width(), b.height());
        GraphicsDevice bestScreen = null;
        Rectangle bestLogicalBounds = null;
        long bestArea = 0L;
        for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            var config = device.getDefaultConfiguration();
            Rectangle logicalWindow = physicalToLogical(physicalBounds, config.getDefaultTransform());
            Rectangle intersection = config.getBounds().intersection(logicalWindow);
            if (!intersection.isEmpty()) {
                long area = (long) intersection.width * intersection.height;
                if (area > bestArea) {
                    bestArea = area;
                    bestScreen = device;
                    bestLogicalBounds = logicalWindow;
                }
            }
        }
        if (bestScreen == null || bestLogicalBounds == null) {
            return Optional.empty();
        }
        return Optional.of(capture(bestScreen, bestLogicalBounds));
    }

    /** Converts physical pixel coordinates to AWT logical coordinates using a device's DPI transform. */
    static Rectangle physicalToLogical(Rectangle physical, AffineTransform deviceTransform) {
        if (deviceTransform == null) {
            return new Rectangle(physical);
        }
        double scaleX = deviceTransform.getScaleX();
        double scaleY = deviceTransform.getScaleY();
        if (scaleX <= 0.0 || scaleY <= 0.0) {
            return new Rectangle(physical);
        }
        if (Math.abs(scaleX - 1.0) < 1e-6 && Math.abs(scaleY - 1.0) < 1e-6) {
            return new Rectangle(physical);
        }
        int x = (int) Math.round(physical.x / scaleX);
        int y = (int) Math.round(physical.y / scaleY);
        int width = Math.max(1, (int) Math.round(physical.width / scaleX));
        int height = Math.max(1, (int) Math.round(physical.height / scaleY));
        return new Rectangle(x, y, width, height);
    }

    static Rectangle captureBounds(Rectangle screen, Rectangle region) {
        Rectangle clipped = screen.intersection(region);
        if (clipped.isEmpty()) {
            throw new IllegalArgumentException("The capture region must cover part of the selected screen.");
        }
        return clipped;
    }
}
