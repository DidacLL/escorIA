package escoria.operations.recognition;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.operations.support.ModelConfig;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Optical character recognition over an image or PDF file using Tesseract (Tess4J).
 * Reads {@code tesseract.tessdata} and {@code tesseract.language} from {@code models.properties}
 * when not overridden in the input.
 */
public class OcrRecognize extends Operation<OcrRecognize.Input, OcrRecognize.Result> {

    public record Input(String filePath, String language) {}

    public record Result(String text, String language) {}

    public OcrRecognize(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.filePath() == null || input.filePath().isBlank()) {
            throw new IllegalArgumentException("filePath is required.");
        }
        Path file = Path.of(input.filePath());
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("File not found: " + file);
        }
        var config = ModelConfig.load();
        Path tessdata = config.requirePath("tesseract.tessdata");
        String language = (input.language() != null && !input.language().isBlank())
            ? input.language().strip()
            : config.get("tesseract.language", "eng");

        return recognize(file, tessdata, language);
    }

    /** Uses trained data in the supplied directory to read the requested language from a file. */
    public static Result recognize(Path file, Path tessdata, String language) {
        var tesseract = new Tesseract();
        tesseract.setDatapath(tessdata.toString());
        tesseract.setLanguage(language);
        try {
            String text = tesseract.doOCR(file.toFile());
            return new Result(text == null ? "" : text.strip(), language);
        } catch (TesseractException failure) {
            throw new IllegalStateException("Tesseract OCR failed: " + failure.getMessage(), failure);
        }
    }
}
