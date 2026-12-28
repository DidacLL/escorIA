package escoria.operations.ocr;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.operations.support.ModelConfig;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import net.sourceforge.tess4j.ITessAPI;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Optical character recognition over an image or PDF file using Tesseract (Tess4J).
 * Reads {@code tesseract.tessdata} and {@code tesseract.language} from {@code escoria.properties}
 * when not overridden in the input.
 */
@Describe(title = "OCR Recognize", category = "Documents & Media", value = "Recognizes printed text and word positions from an image or scanned PDF.")
public class OcrRecognize extends Operation<OcrRecognize.Input, OcrRecognize.Result> {

    @Describe("Image or PDF file to scan with Tesseract OCR.")
    public record Input(
        @Describe("Path to the image (PNG, JPG, TIFF) or PDF file to scan.") String filePath,
        @Describe("Optional Tesseract language code (for example eng, cat, spa); leave blank to use default.") String language,
        @Describe("PDF page number, starting at 1. Leave blank for all pages or for an image.")
        Integer page
    ) {
        public Input(String filePath, String language) { this(filePath, language, null); }
    }

    /** One-based page, pixel coordinates from the top left, native confidence (0–100). */
    public record TextBox(String text, int page, int x, int y, int width, int height, float confidence) {}

    public record Result(String text, String language, List<TextBox> boxes) {}

    public OcrRecognize(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.filePath() == null || input.filePath().isBlank()) {
            throw new IllegalArgumentException("filePath is required.");
        }
        Path file = Path.of(input.filePath());
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("File not found: " + file);
        }
        var config = ModelConfig.loadFromRoot(core.getRoot());
        Path tessdata = config.requirePath("tesseract.tessdata");
        String language = (input.language() != null && !input.language().isBlank())
            ? input.language().strip()
            : config.get("tesseract.language", "eng");

        return recognize(file, tessdata, language, input.page());
    }

    /** Uses trained data in the supplied directory to read the requested language from a file. */
    public static Result recognize(Path file, Path tessdata, String language) {
        return recognize(file, tessdata, language, null);
    }

    /** A null page recognizes all pages; otherwise selects one one-based PDF page. */
    private static Result recognize(Path file, Path tessdata, String language, Integer page) {
        var tesseract = new Tesseract();
        tesseract.setDatapath(tessdata.toString());
        tesseract.setLanguage(language);
        try {
            var text = new StringBuilder();
            var boxes = new ArrayList<TextBox>();
            if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
                // Render selected (or all) PDF pages at 300 DPI before running OCR.
                try (var document = Loader.loadPDF(file.toFile())) {
                    var renderer = new PDFRenderer(document);
                    if (page != null && (page < 1 || page > document.getNumberOfPages())) {
                        throw new IllegalArgumentException("PDF page out of range.");
                    }
                    int start = page == null ? 0 : page - 1;
                    int end = page == null ? document.getNumberOfPages() : page;
                    for (int i = start; i < end; i++) {
                        if (i > start) text.append('\f');
                        recognizePage(tesseract, renderer.renderImageWithDPI(i, 300), i + 1, text, boxes);
                    }
                }
            } else {
                // Image input (PNG, JPEG, multi-frame TIFF, etc.): iterate through all frames.
                if (page != null) throw new IllegalArgumentException("Page selection requires PDF.");
                try (var stream = ImageIO.createImageInputStream(file.toFile())) {
                    if (stream == null) throw new IOException("Cannot open image: " + file);
                    var readers = ImageIO.getImageReaders(stream);
                    if (!readers.hasNext()) throw new IOException("Unsupported image: " + file);
                    var reader = readers.next();
                    try {
                        reader.setInput(stream);
                        int count = reader.getNumImages(true);
                        for (int i = 0; i < count; i++) {
                            if (i > 0) text.append('\f');
                            recognizePage(tesseract, reader.read(i), i + 1, text, boxes);
                        }
                    } finally {
                        reader.dispose();
                    }
                }
            }
            return new Result(text.toString(), language, List.copyOf(boxes));
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot read OCR input: " + file, failure);
        } catch (TesseractException failure) {
            throw new IllegalStateException("Tesseract OCR failed: " + failure.getMessage(), failure);
        }
    }

    /**
     * Runs a single Tesseract word-recognition pass per page so both recognized text and
     * spatial bounding boxes come from one pass (avoiding redundant double-OCR per page).
     */
    private static void recognizePage(Tesseract tesseract, BufferedImage image, int page,
                                      StringBuilder text, List<TextBox> boxes) throws TesseractException {
        var words = tesseract.getWords(image, ITessAPI.TessPageIteratorLevel.RIL_WORD);
        if (words == null || words.isEmpty()) {
            String fallback = tesseract.doOCR(image);
            if (fallback != null) {
                text.append(fallback.strip());
            }
            return;
        }

        var pageText = new StringBuilder();
        int previousBottom = -1;
        for (var word : words) {
            String token = word.getText() == null ? "" : word.getText().strip();
            var bounds = word.getBoundingBox();
            boxes.add(new TextBox(word.getText(), page, bounds.x, bounds.y,
                    bounds.width, bounds.height, word.getConfidence()));
            if (token.isEmpty()) {
                continue;
            }
            if (!pageText.isEmpty()) {
                // Insert a newline when the next word starts vertically below the previous word box.
                boolean newLine = previousBottom >= 0 && bounds.y >= previousBottom;
                pageText.append(newLine ? '\n' : ' ');
            }
            pageText.append(token);
            previousBottom = bounds.y + bounds.height;
        }
        text.append(pageText.toString().strip());
    }
}
