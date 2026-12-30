package escoria.routines.desktop;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.operations.ocr.OcrRecognize;
import escoria.protocol.InputHint;
import escoria.toolkit.DesktopAccess;

import javax.imageio.ImageIO;
import java.awt.AWTException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Contextual desktop Routine that captures a specific desktop window (or the current foreground
 * window) via {@link DesktopAccess} and extracts visible text through {@link OcrRecognize}.
 */
@Describe(
    title = "Window OCR Extract",
    category = "Desktop Assistance",
    value = "Captures the active or specified desktop window and extracts visible text using Tesseract OCR."
)
public class WindowOcrExtractRoutine
        extends Routine<WindowOcrExtractRoutine.Input, WindowOcrExtractRoutine.Result> {

    @Describe("Optional window handle and OCR language override.")
    public record Input(
        @Describe("Optional native window handle (HWND on Windows). Leave blank to capture the current foreground window.")
        Long windowHandle,
        @Describe(value = "Optional Tesseract language code (for example eng, cat, spa); leave blank for configured default.", inputHint = InputHint.SHORT_TEXT)
        String language
    ) {
        public Input() {
            this(null, null);
        }
    }

    @Describe("Recognized text and capture geometry of the scanned window.")
    public record Result(
        String text,
        String language,
        int x,
        int y,
        int width,
        int height
    ) {}

    public WindowOcrExtractRoutine(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        Long handle = input == null ? null : input.windowHandle();
        String language = input == null ? null : input.language();

        Optional<DesktopAccess.Capture> captured;
        try {
            captured = (handle != null && handle != 0L)
                ? DesktopAccess.captureWindow(handle)
                : DesktopAccess.captureForegroundWindow();
        } catch (AWTException unavailable) {
            throw new IllegalStateException("Desktop window capture is unavailable: " + unavailable.getMessage(), unavailable);
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot capture desktop window.", failure);
        }

        if (captured.isEmpty()) {
            throw new IllegalStateException("No visible target window was available to capture.");
        }

        DesktopAccess.Capture capture = captured.get();
        Path tempPng = null;
        try {
            tempPng = Files.createTempFile("escoria-window-ocr-", ".png");
            ImageIO.write(capture.image(), "png", tempPng.toFile());
            OcrRecognize.Result recognized = core.run(
                OcrRecognize.class,
                new OcrRecognize.Input(tempPng.toString(), language, null)
            ).await();
            return new Result(
                recognized.text(),
                recognized.language(),
                capture.x(),
                capture.y(),
                capture.image().getWidth(),
                capture.image().getHeight()
            );
        } catch (IOException failure) {
            throw new UncheckedIOException("Failed to write temporary window capture for OCR.", failure);
        } finally {
            if (tempPng != null) {
                try {
                    Files.deleteIfExists(tempPng);
                } catch (IOException ignored) {
                    // Best-effort temp cleanup.
                }
            }
        }
    }
}
