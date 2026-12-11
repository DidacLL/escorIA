package escoria.core.computer;

import escoria.callable.computer.ClipboardText;
import escoria.callable.computer.ClipboardWriteReceipt;
import escoria.callable.computer.DispatchReceipt;
import escoria.callable.computer.ScreenInfo;
import escoria.callable.computer.ScreenRegion;
import escoria.core.files.LocalFiles;

import java.awt.AWTException;
import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

public final class DesktopAccess {
    private DesktopAccess() {}

    public static DispatchReceipt openFile(Path input, Consumer<String> effect) throws IOException {
        Path path = LocalFiles.requireAbsolute(input).normalize();
        var attributes = Files.readAttributes(path, BasicFileAttributes.class);
        if (!attributes.isDirectory() && !attributes.isRegularFile()) {
            throw new IllegalArgumentException("Expected a file or directory to open: " + path);
        }
        desktop(Desktop.Action.OPEN).open(path.toFile());
        effect.accept("Dispatched file or directory to its registered handler: " + path);
        return new DispatchReceipt(path.toString());
    }

    public static DispatchReceipt openUri(URI uri, Consumer<String> effect) throws IOException, InterruptedException {
        if (!uri.isAbsolute()) throw new IllegalArgumentException("Expected an absolute URI");
        if (ApplicationAccess.isWindows()) {
            if (GraphicsEnvironment.isHeadless()) throw new UnsupportedOperationException("Requires an interactive desktop");
            ApplicationAccess.openWindowsUri(uri.toString(), effect);
        } else {
            desktop(Desktop.Action.BROWSE).browse(uri);
        }
        effect.accept("Dispatched URI to its registered handler: " + uri);
        return new DispatchReceipt(uri.toString());
    }

    private static Desktop desktop(Desktop.Action action) {
        if (!Desktop.isDesktopSupported()) throw new UnsupportedOperationException("Desktop dispatch unavailable");
        Desktop desktop = Desktop.getDesktop();
        if (!desktop.isSupported(action)) throw new UnsupportedOperationException("Desktop action unavailable: " + action);
        return desktop;
    }

    public static ClipboardText readClipboard() throws IOException, UnsupportedFlavorException {
        var value = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
        if (value == null || !value.isDataFlavorSupported(DataFlavor.stringFlavor)) {
            return new ClipboardText(Optional.empty());
        }
        if (!(value.getTransferData(DataFlavor.stringFlavor) instanceof String text)) {
            throw new IOException("Clipboard transfer did not supply text");
        }
        return new ClipboardText(Optional.of(text));
    }

    public static ClipboardWriteReceipt writeClipboard(String text, Consumer<String> effect) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        effect.accept("Clipboard accepted text with " + text.length() + " UTF-16 code units");
        return new ClipboardWriteReceipt(text.length());
    }

    public static List<ScreenInfo> screens() {
        var devices = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
        var screens = new ArrayList<ScreenInfo>(devices.length);
        for (int index = 0; index < devices.length; index++) {
            var configuration = devices[index].getDefaultConfiguration();
            var bounds = configuration.getBounds();
            var transform = configuration.getDefaultTransform();
            screens.add(new ScreenInfo(index, bounds.x, bounds.y, bounds.width, bounds.height,
                    transform.getScaleX(), transform.getScaleY()));
        }
        return screens;
    }

    public static BufferedImage capture(ScreenRegion region) throws AWTException, IOException {
        var devices = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
        if (region.screenIndex() < 0 || region.screenIndex() >= devices.length) {
            throw new IllegalArgumentException("Screen index not present: " + region.screenIndex());
        }
        var device = devices[region.screenIndex()];
        var bounds = device.getDefaultConfiguration().getBounds();
        if (region.x() < 0 || region.y() < 0 || region.width() <= 0 || region.height() <= 0
                || (long) region.x() + region.width() > bounds.width
                || (long) region.y() + region.height() > bounds.height) {
            throw new IllegalArgumentException("Capture region must be contained in the selected screen");
        }
        var rectangle = new Rectangle(Math.addExact(bounds.x, region.x()), Math.addExact(bounds.y, region.y()),
                region.width(), region.height());
        Image image = new Robot(device).createMultiResolutionScreenCapture(rectangle).getResolutionVariants().stream()
                .max(Comparator.comparingLong(variant -> (long) variant.getWidth(null) * variant.getHeight(null)))
                .orElseThrow(() -> new IOException("Screen capture returned no image"));
        if (image instanceof BufferedImage pixels) return pixels;
        if (image.getWidth(null) <= 0 || image.getHeight(null) <= 0) {
            throw new IOException("Screen capture returned invalid dimensions");
        }
        var pixels = new BufferedImage(image.getWidth(null), image.getHeight(null), BufferedImage.TYPE_INT_ARGB);
        var graphics = pixels.createGraphics();
        try {
            if (!graphics.drawImage(image, 0, 0, null)) throw new IOException("Incomplete screen capture");
        } finally {
            graphics.dispose();
        }
        return pixels;
    }
}
