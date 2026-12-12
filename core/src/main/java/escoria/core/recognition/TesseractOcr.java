package escoria.core.recognition;

import com.sun.jna.Pointer;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.recognition.OcrInput;
import escoria.callable.recognition.OcrResult;
import escoria.callable.recognition.OcrWord;
import escoria.callable.recognition.RecognizeImageText;
import escoria.core.Settings;
import net.sourceforge.tess4j.TessAPI;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.ref.Reference;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public final class TesseractOcr extends Operation<OcrInput, OcrResult> implements RecognizeImageText {
    private final Settings settings;

    public TesseractOcr(RuntimeBindings bindings, Settings settings) {
        super(bindings);
        this.settings = settings;
    }

    public String unavailableReason() {
        var configuration = settings.effective(RecognitionSettings.TESSERACT);
        if (!configuration.has("dataDirectory") || !configuration.has("engineMode")
                || configuration.path("languages").isEmpty()
                || !Files.isDirectory(Path.of(configuration.path("dataDirectory").textValue()))) {
            return "Configure a traineddata directory, engine mode and at least one installed OCR language";
        }
        return null;
    }

    @Override
    protected OcrResult execute(OcrInput input) throws IOException {
        if (input == null || input.languageTags().isEmpty()) {
            throw new IllegalArgumentException("OCR requires an image and at least one language");
        }
        var tags = new LinkedHashSet<String>();
        for (String requested : input.languageTags()) {
            if (!tags.add(RecognitionSettings.languageTag(requested))) {
                throw new IllegalArgumentException("Duplicate OCR language: " + requested);
            }
        }

        var configuration = settings.effective(RecognitionSettings.TESSERACT);
        if (!configuration.has("dataDirectory") || !configuration.has("engineMode")) {
            throw new IOException("Missing or invalid Tesseract directory or engine settings");
        }
        var directory = Path.of(configuration.path("dataDirectory").textValue());
        var languages = new ArrayList<String>();
        for (String tag : tags) {
            var name = configuration.path("languages").path(tag);
            if (!name.isTextual()) {
                throw new IllegalArgumentException("No installed Tesseract language configured for " + tag);
            }
            languages.add(name.textValue());
        }

        var image = input.image();
        int width = image.getWidth();
        int height = image.getHeight();
        var raster = grayscale(image);
        int pageMode = switch (input.layout()) {
            case AUTO -> 3;
            case SINGLE_BLOCK -> 6;
            case SPARSE_TEXT -> 11;
        };
        try {
            return recognize(directory, String.join("+", languages), configuration.path("engineMode").intValue(),
                    pageMode, raster, width, height);
        } catch (LinkageError failure) {
            throw new IOException("Cannot load the Tesseract native adapter", failure);
        } finally {
            Reference.reachabilityFence(raster);
        }
    }

    private static OcrResult recognize(Path directory, String languages, int engine, int pageMode,
                                       ByteBuffer raster, int width, int height) throws IOException {
        var api = TessAPI.INSTANCE;
        var handle = api.TessBaseAPICreate();
        if (handle == null || handle.getPointer() == null) {
            throw new IOException("Tesseract could not create a recognition handle");
        }
        try {
            if (api.TessBaseAPIInit2(handle, directory.toString(), languages, engine) != 0) {
                throw new IOException("Tesseract could not initialize " + languages + " from " + directory);
            }
            api.TessBaseAPISetPageSegMode(handle, pageMode);
            api.TessBaseAPISetImage(handle, raster, width, height, 1, width);
            if (api.TessBaseAPIRecognize(handle, null) != 0) {
                throw new IOException("Tesseract recognition failed");
            }
            String text = readText(api, api.TessBaseAPIGetUTF8Text(handle), "text");
            String tsv = readText(api, api.TessBaseAPIGetTsvText(handle, 0), "word locations");
            var words = parseWordLocations(tsv, width, height);
            return new OcrResult(words.isEmpty() && text.isBlank() ? "" : text, width, height, words);
        } finally {
            api.TessBaseAPIDelete(handle);
        }
    }

    private static ByteBuffer grayscale(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        if (width <= 0 || height <= 0 || (long) width * height > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Unrepresentable OCR image dimensions: " + width + "x" + height);
        }
        var buffer = ByteBuffer.allocateDirect(width * height);
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            image.getRGB(0, y, width, 1, row, 0, width);
            for (int pixel : row) {
                int alpha = pixel >>> 24;
                int red = (pixel >>> 16) & 255;
                int green = (pixel >>> 8) & 255;
                int blue = pixel & 255;
                int luminance = (299 * red + 587 * green + 114 * blue + 500) / 1000;
                buffer.put((byte) ((alpha * luminance + (255 - alpha) * 255 + 127) / 255));
            }
        }
        return buffer.flip();
    }

    private static String readText(TessAPI api, Pointer pointer, String name) throws IOException {
        if (pointer == null) throw new IOException("Tesseract did not return " + name);
        try {
            return pointer.getString(0, "UTF-8").replace("\r\n", "\n").replace('\r', '\n');
        } finally {
            api.TessDeleteText(pointer);
        }
    }

    private static List<OcrWord> parseWordLocations(String tsv, int imageWidth, int imageHeight) throws IOException {
        var words = new ArrayList<OcrWord>();
        for (String row : tsv.lines().toList()) {
            if (row.isEmpty() || row.startsWith("level\t")) continue;
            String[] fields = row.split("\t", 12);
            try {
                int level = Integer.parseInt(fields[0]);
                if (level < 1 || level > 5 || fields.length != 12) {
                    throw new IOException("Invalid Tesseract word location row: " + row);
                }
                if (level != 5) continue;
                int left = Integer.parseInt(fields[6]);
                int top = Integer.parseInt(fields[7]);
                int width = Integer.parseInt(fields[8]);
                int height = Integer.parseInt(fields[9]);
                double confidence = Double.parseDouble(fields[10]) / 100;
                if (left < 0 || top < 0 || width <= 0 || height <= 0 || (long) left + width > imageWidth
                        || (long) top + height > imageHeight || !Double.isFinite(confidence)
                        || confidence < 0 || confidence > 1 || fields[11].isEmpty()) {
                    throw new IOException("Invalid Tesseract word location or confidence: " + row);
                }
                words.add(new OcrWord(fields[11], left, top, width, height, confidence));
            } catch (NumberFormatException failure) {
                throw new IOException("Invalid Tesseract word location row: " + row, failure);
            }
        }
        return words;
    }
}
