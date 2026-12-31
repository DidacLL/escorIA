package escoria.toolkit;

import java.awt.AWTException;
import java.awt.GraphicsConfiguration;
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
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Optional AWT and OS-assisted screen capture helpers that retain the screen and coordinate origin
 * of the captured image. Pointer and keyboard input are available through {@link DesktopInput} or
 * ordinary AWT APIs. Callers can sample physical button state through {@link MouseButtons}.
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

        /**
         * Returns the fraction of pixels in {@code [0.0, 1.0]} that differ between this capture
         * and {@code other}. Returns {@code 1.0} if the captures have different dimensions.
         */
        public double diffRatio(Capture other) {
            return diffRatio(other, 0);
        }

        /**
         * Returns the fraction of pixels in {@code [0.0, 1.0]} where any RGB channel differs by
         * more than {@code channelTolerance} (inclusive threshold, in {@code [0, 255]}).
         * Returns {@code 1.0} if the captures have different dimensions.
         */
        public double diffRatio(Capture other, int channelTolerance) {
            Objects.requireNonNull(other, "Comparison capture must not be null.");
            if (channelTolerance < 0 || channelTolerance > 255) {
                throw new IllegalArgumentException("Channel tolerance must be in [0, 255].");
            }
            BufferedImage a = this.image;
            BufferedImage b = other.image;
            if (a == null || b == null) {
                throw new IllegalArgumentException("Capture images must not be null.");
            }
            int width = a.getWidth();
            int height = a.getHeight();
            if (width != b.getWidth() || height != b.getHeight()) {
                return 1.0;
            }
            long total = (long) width * height;
            if (total == 0) {
                return 0.0;
            }
            int[] pixelsA = a.getRGB(0, 0, width, height, null, 0, width);
            int[] pixelsB = b.getRGB(0, 0, width, height, null, 0, width);
            long changed = 0;
            if (channelTolerance == 0) {
                for (int i = 0; i < pixelsA.length; i++) {
                    if ((pixelsA[i] & 0x00FFFFFF) != (pixelsB[i] & 0x00FFFFFF)) {
                        changed++;
                    }
                }
            } else {
                for (int i = 0; i < pixelsA.length; i++) {
                    int pa = pixelsA[i];
                    int pb = pixelsB[i];
                    int dr = Math.abs(((pa >>> 16) & 0xFF) - ((pb >>> 16) & 0xFF));
                    int dg = Math.abs(((pa >>> 8) & 0xFF) - ((pb >>> 8) & 0xFF));
                    int db = Math.abs((pa & 0xFF) - (pb & 0xFF));
                    if (dr > channelTolerance || dg > channelTolerance || db > channelTolerance) {
                        changed++;
                    }
                }
            }
            return (double) changed / (double) total;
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
        Objects.requireNonNull(screen, "Screen device must not be null.");
        Objects.requireNonNull(region, "Capture region must not be null.");
        Rectangle bounds = captureBounds(screen.getDefaultConfiguration().getBounds(), region);
        var image = new Robot(screen).createScreenCapture(bounds);
        return new Capture(screen, bounds.x, bounds.y, image);
    }

    /** Captures a region centered at the current pointer position, clipped to the pointer's screen. */
    public static Capture captureAroundPointer(int width, int height) throws AWTException {
        validatePositiveDimensions(width, height);
        requireInteractiveDesktop();
        var pointer = MouseInfo.getPointerInfo();
        if (pointer == null) {
            throw new AWTException("No pointer position is available.");
        }
        Point location = pointer.getLocation();
        return capture(pointer.getDevice(),
            new Rectangle(location.x - width / 2, location.y - height / 2, width, height));
    }

    /**
     * Captures a region centered around the active text caret or focused control when available
     * on the OS (currently Windows via {@code GetGUIThreadInfo}), falling back to
     * {@link #captureAroundPointer(int, int)} when no focus or caret position is reported.
     */
    public static Capture captureAroundFocusOrPointer(int width, int height) throws AWTException {
        validatePositiveDimensions(width, height);
        requireInteractiveDesktop();
        if (isWindows()) {
            try {
                Optional<Point> focusPoint = WindowsAppWindows.focusOrCaretScreenPoint();
                if (focusPoint.isPresent()) {
                    Optional<DeviceRegion> mapped = mapPhysicalPointToRegion(
                        focusPoint.get(), width, height,
                        GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices());
                    if (mapped.isPresent()) {
                        return capture(mapped.get().screen(), mapped.get().region());
                    }
                }
            } catch (IOException ignored) {
                // Fall back to pointer capture if OS focus inspection fails.
            }
        }
        return captureAroundPointer(width, height);
    }

    /**
     * Captures the visible bounds of the window identified by its native handle, returning empty
     * if the handle is not a visible non-minimized window or window capture is unsupported on the OS.
     */
    public static Optional<Capture> captureWindow(long windowHandle) throws AWTException, IOException {
        if (windowHandle == 0) {
            return Optional.empty();
        }
        requireInteractiveDesktop();
        if (!isWindows()) {
            return Optional.empty();
        }
        Optional<Rectangle> physical = WindowsAppWindows.windowBounds(windowHandle);
        if (physical.isEmpty()) {
            return Optional.empty();
        }
        return capturePhysicalRectangle(physical.get());
    }

    /**
     * Captures the visible bounds of the current OS foreground window, returning empty if no
     * visible foreground window is available or window capture is unsupported on the OS.
     */
    public static Optional<Capture> captureForegroundWindow() throws AWTException, IOException {
        requireInteractiveDesktop();
        if (!isWindows()) {
            return Optional.empty();
        }
        Optional<Rectangle> physical = WindowsAppWindows.foregroundWindowBounds();
        if (physical.isEmpty()) {
            return Optional.empty();
        }
        return capturePhysicalRectangle(physical.get());
    }

    private static Optional<Capture> capturePhysicalRectangle(Rectangle physicalBounds) throws AWTException {
        GraphicsDevice[] devices = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
        Optional<DeviceRegion> mapped = mapPhysicalBounds(physicalBounds, devices);
        if (mapped.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(capture(mapped.get().screen(), mapped.get().region()));
    }

    record DeviceRegion(GraphicsDevice screen, Rectangle region) {}

    record ScreenMetrics(Rectangle logicalBounds, double scaleX, double scaleY) {
        Rectangle physicalBounds() {
            // Windows AWT keeps the absolute monitor origin and scales coordinates relative to it.
            int pw = Math.max(1, (int) Math.round(logicalBounds.width * scaleX));
            int ph = Math.max(1, (int) Math.round(logicalBounds.height * scaleY));
            return new Rectangle(logicalBounds.x, logicalBounds.y, pw, ph);
        }

        Rectangle toLogical(Rectangle physical) {
            Rectangle physScreen = physicalBounds();
            int lx = logicalBounds.x + (int) Math.floor((physical.x - physScreen.x) / scaleX);
            int ly = logicalBounds.y + (int) Math.floor((physical.y - physScreen.y) / scaleY);
            int right = logicalBounds.x + (int) Math.ceil(((long) physical.x + physical.width - physScreen.x) / scaleX);
            int bottom = logicalBounds.y + (int) Math.ceil(((long) physical.y + physical.height - physScreen.y) / scaleY);
            return new Rectangle(lx, ly, Math.max(1, right - lx), Math.max(1, bottom - ly));
        }

        Point toLogical(Point physical) {
            Rectangle physScreen = physicalBounds();
            int lx = logicalBounds.x + (int) Math.floor((physical.x - physScreen.x) / scaleX);
            int ly = logicalBounds.y + (int) Math.floor((physical.y - physScreen.y) / scaleY);
            return new Point(lx, ly);
        }
    }

    static Optional<DeviceRegion> mapPhysicalBounds(Rectangle physicalBounds, GraphicsDevice[] devices) {
        if (physicalBounds == null || physicalBounds.isEmpty() || devices == null || devices.length == 0) {
            return Optional.empty();
        }
        GraphicsDevice bestDevice = null;
        Rectangle bestRegion = null;
        long bestArea = 0;

        for (GraphicsDevice device : devices) {
            ScreenMetrics metrics = screenMetrics(device);
            Rectangle overlap = metrics.physicalBounds().intersection(physicalBounds);
            if (!overlap.isEmpty()) {
                long area = (long) overlap.width * overlap.height;
                if (area > bestArea) {
                    bestArea = area;
                    bestDevice = device;
                    bestRegion = metrics.toLogical(overlap);
                }
            }
        }
        if (bestDevice == null || bestRegion == null || bestRegion.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new DeviceRegion(bestDevice, bestRegion));
    }

    static Optional<DeviceRegion> mapPhysicalPointToRegion(
        Point physicalPoint, int width, int height, GraphicsDevice[] devices
    ) {
        if (physicalPoint == null || devices == null || devices.length == 0) {
            return Optional.empty();
        }
        for (GraphicsDevice device : devices) {
            ScreenMetrics metrics = screenMetrics(device);
            if (metrics.physicalBounds().contains(physicalPoint)) {
                Point logical = metrics.toLogical(physicalPoint);
                Rectangle region = new Rectangle(logical.x - width / 2, logical.y - height / 2, width, height);
                Rectangle clipped = metrics.logicalBounds().intersection(region);
                if (!clipped.isEmpty()) {
                    return Optional.of(new DeviceRegion(device, clipped));
                }
            }
        }
        return Optional.empty();
    }

    private static ScreenMetrics screenMetrics(GraphicsDevice device) {
        GraphicsConfiguration config = device.getDefaultConfiguration();
        AffineTransform transform = config.getDefaultTransform();
        double sx = transform == null || transform.getScaleX() <= 0 ? 1.0 : transform.getScaleX();
        double sy = transform == null || transform.getScaleY() <= 0 ? 1.0 : transform.getScaleY();
        return new ScreenMetrics(config.getBounds(), sx, sy);
    }

    static Rectangle captureBounds(Rectangle screen, Rectangle region) {
        Rectangle clipped = screen.intersection(region);
        if (clipped.isEmpty()) {
            throw new IllegalArgumentException("The capture region must cover part of the selected screen.");
        }
        return clipped;
    }

    private static void validatePositiveDimensions(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Capture width and height must be positive.");
        }
    }

    private static void requireInteractiveDesktop() throws AWTException {
        if (GraphicsEnvironment.isHeadless()) {
            throw new AWTException("Screen capture requires an interactive desktop.");
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }
}
