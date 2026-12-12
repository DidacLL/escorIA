package escoria.core.computer;

import com.sun.management.OperatingSystemMXBean;
import escoria.callable.NoInput;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.computer.ClipboardText;
import escoria.callable.computer.ClipboardWriteReceipt;
import escoria.callable.computer.DispatchReceipt;
import escoria.callable.computer.ProcessInfo;
import escoria.callable.computer.ProcessSnapshot;
import escoria.callable.computer.ScreenInfo;
import escoria.callable.computer.ScreenRegion;
import escoria.callable.computer.SystemObservation;
import escoria.callable.computer.SystemRequest;
import escoria.callable.computer.VolumeObservation;

import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

public final class ComputerOperations {
    private static final Object CLIPBOARD = new Object();

    private ComputerOperations() {}

    public static String displayUnavailable() {
        return GraphicsEnvironment.isHeadless() ? "No interactive desktop is available" : null;
    }

    public static String desktopUnavailable(Desktop.Action action) {
        if (!Desktop.isDesktopSupported()) return "Desktop dispatch is unavailable";
        return Desktop.getDesktop().isSupported(action) ? null : "Desktop does not support " + action;
    }

    private static Desktop desktop(Desktop.Action action) {
        String unavailable = desktopUnavailable(action);
        if (unavailable != null) throw new UnsupportedOperationException(unavailable);
        return Desktop.getDesktop();
    }

    public static final class OpenFile extends Operation<Path, DispatchReceipt> {
        public OpenFile(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected DispatchReceipt execute(Path input) throws IOException {
            if (!input.isAbsolute()) throw new IllegalArgumentException("Expected an absolute path");
            Path target = input.toRealPath();
            var attributes = Files.readAttributes(target, BasicFileAttributes.class);
            if (!attributes.isDirectory() && !attributes.isRegularFile()) {
                throw new IllegalArgumentException("Expected an existing file or directory: " + input);
            }
            desktop(Desktop.Action.OPEN).open(target.toFile());
            reportEffect("Dispatched file open: " + target);
            return new DispatchReceipt(target.toString());
        }
    }

    public static final class OpenUri extends Operation<URI, DispatchReceipt> {
        public OpenUri(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected DispatchReceipt execute(URI input) throws IOException {
            if (!input.isAbsolute()) throw new IllegalArgumentException("Expected an absolute URI");
            desktop(Desktop.Action.BROWSE).browse(input);
            reportEffect("Dispatched URI: " + input);
            return new DispatchReceipt(input.toString());
        }
    }

    public static final class ReadClipboard extends Operation<NoInput, ClipboardText> {
        public ReadClipboard(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected ClipboardText execute(NoInput input) throws Exception {
            synchronized (CLIPBOARD) {
                var contents = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
                if (contents == null || !contents.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                    return new ClipboardText(Optional.empty());
                }
                Object text = contents.getTransferData(DataFlavor.stringFlavor);
                if (!(text instanceof String value)) throw new IOException("Clipboard transfer did not supply text");
                return new ClipboardText(Optional.of(value));
            }
        }
    }

    public static final class WriteClipboard extends Operation<String, ClipboardWriteReceipt> {
        public WriteClipboard(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected ClipboardWriteReceipt execute(String input) {
            synchronized (CLIPBOARD) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(input), null);
            }
            reportEffect("Replaced clipboard contents with text (" + input.length() + " UTF-16 code units)");
            return new ClipboardWriteReceipt(input.length());
        }
    }

    public static final class ReadImage extends Operation<Path, BufferedImage> {
        public ReadImage(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected BufferedImage execute(Path input) throws IOException {
            return ImageFiles.read(input);
        }
    }

    public static final class CaptureScreen extends Operation<ScreenRegion, BufferedImage> {
        public CaptureScreen(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected BufferedImage execute(ScreenRegion input) throws Exception {
            var screens = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
            if (input.screenIndex() < 0 || input.screenIndex() >= screens.length) {
                throw new IllegalArgumentException("No screen at index " + input.screenIndex());
            }
            var screen = screens[input.screenIndex()];
            var bounds = screen.getDefaultConfiguration().getBounds();
            if (input.x() < 0 || input.y() < 0 || input.width() <= 0 || input.height() <= 0
                    || (long) input.x() + input.width() > bounds.width
                    || (long) input.y() + input.height() > bounds.height) {
                throw new IllegalArgumentException("Capture rectangle lies outside the selected screen");
            }
            var rectangle = new Rectangle(Math.addExact(bounds.x, input.x()), Math.addExact(bounds.y, input.y()),
                    input.width(), input.height());
            var image = new Robot(screen).createMultiResolutionScreenCapture(rectangle)
                    .getResolutionVariants().stream()
                    .max(Comparator.comparingLong(variant -> (long) variant.getWidth(null) * variant.getHeight(null)))
                    .orElseThrow(() -> new IOException("No screen raster was returned"));
            if (image instanceof BufferedImage raster) return raster;
            int width = image.getWidth(null);
            int height = image.getHeight(null);
            if (width <= 0 || height <= 0) throw new IOException("Screen image dimensions are unavailable");
            var raster = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            var graphics = raster.createGraphics();
            try {
                if (!graphics.drawImage(image, 0, 0, null)) throw new IOException("Screen image is incomplete");
                return raster;
            } finally {
                graphics.dispose();
            }
        }
    }

    public static final class ListProcesses extends Operation<NoInput, ProcessSnapshot> {
        public ListProcesses(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected ProcessSnapshot execute(NoInput input) {
            Instant observedAt = Instant.now();
            try (var processes = ProcessHandle.allProcesses()) {
                return new ProcessSnapshot(observedAt, processes.map(process -> {
                    var info = process.info();
                    return new ProcessInfo(process.pid(), info.command(), info.startInstant(), info.totalCpuDuration());
                }).sorted(Comparator.comparingLong(ProcessInfo::pid)).toList());
            }
        }
    }

    public static final class ObserveSystem extends Operation<SystemRequest, SystemObservation> {
        public ObserveSystem(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected SystemObservation execute(SystemRequest input) {
            Instant observedAt = Instant.now();
            var os = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
            var totalMemory = os == null ? OptionalLong.empty() : byteCount(os.getTotalMemorySize());
            var freeMemory = os == null ? OptionalLong.empty() : byteCount(os.getFreeMemorySize());
            var volumes = input.volumes().stream().map(ObserveSystem::volume).toList();
            List<ScreenInfo> screens = List.of();
            Optional<String> screenProblem = Optional.empty();
            if (input.includeScreens()) {
                try {
                    screens = screens();
                } catch (RuntimeException unavailable) {
                    screenProblem = Optional.of(unavailable.toString());
                }
            }
            return new SystemObservation(observedAt, System.getProperty("os.name"), System.getProperty("os.version"),
                    System.getProperty("os.arch"), Runtime.getRuntime().availableProcessors(),
                    totalMemory, freeMemory, volumes, screens, screenProblem);
        }

        private static VolumeObservation volume(Path path) {
            OptionalLong total = OptionalLong.empty();
            OptionalLong usable = OptionalLong.empty();
            var problems = new ArrayList<String>();
            try {
                var store = Files.getFileStore(path);
                try {
                    total = byteCount(store.getTotalSpace());
                } catch (IOException | SecurityException unavailable) {
                    problems.add("Total space: " + unavailable);
                }
                try {
                    usable = byteCount(store.getUsableSpace());
                } catch (IOException | SecurityException unavailable) {
                    problems.add("Usable space: " + unavailable);
                }
            } catch (IOException | SecurityException unavailable) {
                problems.add(unavailable.toString());
            }
            return new VolumeObservation(path, total, usable,
                    problems.isEmpty() ? Optional.empty() : Optional.of(String.join("; ", problems)));
        }

        private static List<ScreenInfo> screens() {
            var devices = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
            var result = new ArrayList<ScreenInfo>(devices.length);
            for (int i = 0; i < devices.length; i++) {
                var config = devices[i].getDefaultConfiguration();
                var bounds = config.getBounds();
                var transform = config.getDefaultTransform();
                result.add(new ScreenInfo(i, bounds.x, bounds.y, bounds.width, bounds.height,
                        transform.getScaleX(), transform.getScaleY()));
            }
            return result;
        }

        private static OptionalLong byteCount(long bytes) {
            return bytes >= 0 ? OptionalLong.of(bytes) : OptionalLong.empty();
        }
    }
}
