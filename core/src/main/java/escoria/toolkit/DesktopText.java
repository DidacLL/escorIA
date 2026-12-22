package escoria.toolkit;

import java.awt.Color;
import java.awt.EventQueue;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;

import escoria.protocol.ApplicationPaths;
import javax.swing.BorderFactory;
import javax.swing.JTextArea;
import javax.swing.JWindow;
import javax.swing.Timer;

/** Displays independent, non-focusable text on the owner's interactive desktop. */
public final class DesktopText {

    public enum Position { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, CENTER }

    public record Style(Position position, Color color, int fontSize) {
        public Style {
            Objects.requireNonNull(position);
            Objects.requireNonNull(color);
            if (fontSize <= 0) throw new IllegalArgumentException("Text size must be positive.");
        }

        /** Reads optional desktop.text.position, desktop.text.color (#RRGGBB), and desktop.text.size settings. */
        public static Style defaults() throws IOException {
            var settings = new Properties();
            var file = ApplicationPaths.CONFIGURATION.resolve("escoria.properties");
            if (Files.exists(file)) {
                try (var reader = Files.newBufferedReader(file)) {
                    settings.load(reader);
                }
            }
            return new Style(
                Position.valueOf(settings.getProperty("desktop.text.position", "BOTTOM_RIGHT").strip()
                    .toUpperCase(Locale.ROOT)),
                Color.decode(settings.getProperty("desktop.text.color", "#FFFFFF").strip()),
                Integer.parseInt(settings.getProperty("desktop.text.size", "24").strip()));
        }
    }

    /** A visible overlay can be dismissed before its display time expires. */
    public static final class Overlay implements AutoCloseable {
        private final JWindow window;
        private final Timer timer;

        private Overlay(JWindow window, Timer timer) {
            this.window = window;
            this.timer = timer;
        }

        @Override
        public void close() {
            Runnable dismiss = () -> {
                timer.stop();
                window.dispose();
            };
            if (EventQueue.isDispatchThread()) dismiss.run();
            else EventQueue.invokeLater(dismiss);
        }
    }

    private DesktopText() {}

    public static Overlay showText(String text, Duration duration) throws IOException, InterruptedException {
        return showText(text, Style.defaults(), duration);
    }

    public static Overlay showText(String text, Style style, Duration duration) throws InterruptedException {
        return show(text, style, duration, false);
    }

    /**
     * Shows a caller-supplied suggestion near the current pointer. The caller supplies the selection
     * context and controls when to show it.
     */
    public static Overlay showSuggestion(String text, Duration duration) throws IOException, InterruptedException {
        return show(text, Style.defaults(), duration, true);
    }

    /**
     * Watches for a stationary pointer over selected text until the caller interrupts this thread.
     * Each dwell samples once. The function runs on the calling thread and can return null or blank
     * to suppress the suggestion. Moving the pointer or pressing the primary button dismisses it.
     * Use a background thread, and keep the function responsive to interruption.
     */
    public static void watchSelectionHover(Duration dwell, Duration display, Function<String, String> suggest)
        throws IOException, InterruptedException {
        Objects.requireNonNull(suggest);
        if (dwell.isZero() || dwell.isNegative()) throw new IllegalArgumentException("Hover dwell must be positive.");
        long dwellNanos = dwell.toNanos();
        displayMillis(display);
        if (EventQueue.isDispatchThread()) throw new IllegalStateException("Hover watching requires a background thread.");
        if (GraphicsEnvironment.isHeadless()) throw new UnsupportedOperationException("No interactive desktop.");

        var selection = DesktopSelection.system()
            .orElseThrow(() -> new UnsupportedOperationException("Desktop text selection is unavailable on this system."));
        var buttons = MouseButtons.system();
        var style = Style.defaults();
        Point previous = null;
        long stableSince = 0;
        boolean sampled = false;
        Overlay overlay = null;
        try {
            while (true) {
                var point = hoverPoint(buttons);
                if (point == null || !point.equals(previous)) {
                    if (overlay != null) {
                        overlay.close();
                        overlay = null;
                    }
                    previous = point;
                    stableSince = System.nanoTime();
                    sampled = false;
                } else if (!sampled && System.nanoTime() - stableSince >= dwellNanos) {
                    sampled = true;
                    var text = selection.underPointer();
                    if (text.isPresent() && point.equals(hoverPoint(buttons))) {
                        var suggestion = suggest.apply(text.get());
                        if (Thread.interrupted()) throw new InterruptedException();
                        if (suggestion != null && !suggestion.isBlank() && point.equals(hoverPoint(buttons))) {
                            overlay = show(suggestion, style, display, true);
                        }
                    }
                }
                Thread.sleep(40);
            }
        } finally {
            if (overlay != null) overlay.close();
        }
    }

    private static Point hoverPoint(Optional<MouseButtons> buttons) {
        if (buttons.isPresent() && buttons.get().isDown(MouseButtons.Button.LEFT)) return null;
        var pointer = MouseInfo.getPointerInfo();
        return pointer == null ? null : pointer.getLocation();
    }

    private static int displayMillis(Duration duration) {
        int millis = Math.toIntExact(duration.toMillis());
        if (millis <= 0) throw new IllegalArgumentException("Display duration must be at least one millisecond.");
        return millis;
    }

    private static Overlay show(String text, Style style, Duration duration, boolean nearPointer)
        throws InterruptedException {
        Objects.requireNonNull(text);
        Objects.requireNonNull(style);
        int millis = displayMillis(duration);
        if (GraphicsEnvironment.isHeadless()) throw new UnsupportedOperationException("No interactive desktop.");
        if (EventQueue.isDispatchThread()) return open(text, style, millis, nearPointer);

        var result = new CompletableFuture<Overlay>();
        EventQueue.invokeLater(() -> {
            try {
                result.complete(open(text, style, millis, nearPointer));
            } catch (RuntimeException | Error failure) {
                result.completeExceptionally(failure);
            }
        });
        try {
            return result.get();
        } catch (InterruptedException interrupted) {
            result.thenAccept(Overlay::close);
            throw interrupted;
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof RuntimeException failure) throw failure;
            throw (Error) failed.getCause();
        }
    }

    private static Overlay open(String text, Style style, int millis, boolean nearPointer) {
        var pointer = nearPointer ? MouseInfo.getPointerInfo() : null;
        var device = pointer == null ? GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice()
            : pointer.getDevice();
        if (!device.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)) {
            throw new UnsupportedOperationException("Transparent windows are unavailable on this display.");
        }
        var config = Arrays.stream(device.getConfigurations()).filter(GraphicsConfiguration::isTranslucencyCapable)
            .findFirst().orElseThrow(() -> new UnsupportedOperationException("No translucent display configuration."));
        Rectangle bounds = usableBounds(config);
        var window = new JWindow(config);
        try {
            window.setBackground(new Color(0, 0, 0, 0));
            window.setFocusableWindowState(false);
            window.setAutoRequestFocus(false);
            window.setAlwaysOnTop(true);
            var label = new JTextArea(text);
            label.setEditable(false);
            label.setOpaque(false);
            label.setLineWrap(true);
            label.setWrapStyleWord(true);
            label.setFont(label.getFont().deriveFont((float) style.fontSize()));
            label.setForeground(style.color());
            label.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
            int width = Math.min(label.getPreferredSize().width, Math.min(560, bounds.width));
            label.setSize(width, bounds.height);
            int height = Math.min(label.getPreferredSize().height, bounds.height);
            window.setContentPane(label);
            window.setSize(width, height);
            Point location = place(bounds, width, height, style.position(),
                pointer == null ? null : pointer.getLocation());
            window.setLocation(location);
            var timer = new Timer(millis, event -> window.dispose());
            timer.setRepeats(false);
            window.setVisible(true);
            timer.start();
            return new Overlay(window, timer);
        } catch (RuntimeException | Error failure) {
            window.dispose();
            throw failure;
        }
    }

    private static Rectangle usableBounds(GraphicsConfiguration config) {
        var bounds = config.getBounds();
        var insets = Toolkit.getDefaultToolkit().getScreenInsets(config);
        return new Rectangle(bounds.x + insets.left, bounds.y + insets.top,
            bounds.width - insets.left - insets.right, bounds.height - insets.top - insets.bottom);
    }

    static Point place(Rectangle bounds, int width, int height, Position position, Point pointer) {
        int right = bounds.x + bounds.width - width;
        int bottom = bounds.y + bounds.height - height;
        if (pointer != null) {
            return new Point(Math.clamp(pointer.x + 16, bounds.x, right),
                Math.clamp(pointer.y + 20 <= bottom ? pointer.y + 20 : pointer.y - height,
                    bounds.y, bottom));
        }
        int left = Math.min(right, bounds.x + 16);
        int top = Math.min(bottom, bounds.y + 16);
        right = Math.max(bounds.x, right - 16);
        bottom = Math.max(bounds.y, bottom - 16);
        return switch (position) {
            case TOP_LEFT -> new Point(left, top);
            case TOP_RIGHT -> new Point(right, top);
            case BOTTOM_LEFT -> new Point(left, bottom);
            case BOTTOM_RIGHT -> new Point(right, bottom);
            case CENTER -> new Point(bounds.x + (bounds.width - width) / 2,
                bounds.y + (bounds.height - height) / 2);
        };
    }
}
