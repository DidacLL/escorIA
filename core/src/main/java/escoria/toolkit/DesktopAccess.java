package escoria.toolkit;

import java.awt.AWTException;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.InputEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Optional;

/** Optional AWT helpers for work on the owner's interactive desktop. */
public final class DesktopAccess {

    private DesktopAccess() {}

    /** A capture with the origin of its pixels in the device's AWT coordinate system. */
    public record Capture(int x, int y, BufferedImage image) {}

    /**
     * Captures a region on the given screen at AWT coordinate resolution, clipping it to that screen.
     * The returned origin accounts for clipping. Run the capture outside the AWT event dispatch thread.
     */
    public static Capture capture(GraphicsDevice screen, Rectangle region) throws AWTException {
        Rectangle bounds = captureBounds(screen.getDefaultConfiguration().getBounds(), region);
        var image = new Robot(screen).createScreenCapture(bounds);
        return new Capture(bounds.x, bounds.y, image);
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

    /** Moves to the given point on a screen and clicks the specified mouse button once. */
    public static synchronized void click(GraphicsDevice screen, Point point, int button)
        throws AWTException {
        if (!screen.getDefaultConfiguration().getBounds().contains(point)) {
            throw new IllegalArgumentException("The click point is outside the selected screen.");
        }
        int mask = InputEvent.getMaskForButton(button);
        var robot = new Robot(screen);
        robot.mouseMove(point.x, point.y);
        robot.mousePress(mask);
        robot.mouseRelease(mask);
    }

    /** Reads the desktop clipboard if it offers plain text. An empty string is still text. */
    public static Optional<String> readClipboardText() throws IOException, UnsupportedFlavorException {
        var contents = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
        if (contents == null || !contents.isDataFlavorSupported(DataFlavor.stringFlavor)) {
            return Optional.empty();
        }
        return Optional.ofNullable((String) contents.getTransferData(DataFlavor.stringFlavor));
    }

    /** Replaces the desktop clipboard contents with text. */
    public static void writeClipboardText(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
    }

    static Rectangle captureBounds(Rectangle screen, Rectangle region) {
        Rectangle clipped = screen.intersection(region);
        if (clipped.isEmpty()) {
            throw new IllegalArgumentException("The capture region must cover part of the selected screen.");
        }
        return clipped;
    }
}
