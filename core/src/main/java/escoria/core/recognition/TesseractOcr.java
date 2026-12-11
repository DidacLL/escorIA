package escoria.core.recognition;

import com.fasterxml.jackson.databind.JsonNode;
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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;

public final class TesseractOcr extends Operation<OcrInput, OcrResult> implements RecognizeImageText {
    private final JsonNode settings;

    public TesseractOcr(RuntimeBindings bindings, Settings settings) {
        super(bindings);
        this.settings = RecognitionSettings.tesseract(settings);
    }

    public String unavailableReason() {
        return settings.path("languages").isEmpty()
                ? "Configure a traineddata directory with at least one Tesseract model in tesseract.json." : null;
    }

    @Override
    protected OcrResult execute(OcrInput input) throws IOException {
        if (input == null || input.languageTags().isEmpty()) {
            throw new IllegalArgumentException("Select at least one OCR language");
        }
        var tags = new ArrayList<String>();
        var seen = new HashSet<String>();
        for (String value : input.languageTags()) {
            String tag = RecognitionSettings.languageTag(value);
            if (!seen.add(tag)) throw new IllegalArgumentException("Duplicate OCR language: " + value);
            tags.add(tag);
        }
        var names = new ArrayList<String>();
        for (String tag : tags) {
            names.add(RecognitionSettings.model(settings.path("languages"), tag, "Tesseract"));
        }
        Path directory = Path.of(settings.get("traineddataDirectory").textValue());
        for (String name : names) {
            Path model = directory.resolve(name + ".traineddata");
            if (!RecognitionSettings.readableFile(model)) {
                throw new IOException("Tesseract traineddata is unavailable: " + model);
            }
        }

        BufferedImage image = input.image();
        int width = image.getWidth();
        int height = image.getHeight();
        var pixels = grayscale(image);
        int pageSegmentation = switch (input.layout()) {
            case AUTO -> 3;
            case SINGLE_BLOCK -> 6;
            case SPARSE_TEXT -> 11;
        };
        String languages = String.join("+", names);
        try {
            var api = TessAPI.INSTANCE;
            var handle = api.TessBaseAPICreate();
            if (handle == null || handle.getPointer() == null) {
                throw new IOException("Tesseract could not create an OCR handle");
            }
            try {
                int initialized = api.TessBaseAPIInit2(handle, directory.toString(), languages, 1);
                if (initialized != 0) throw new IOException("Tesseract could not initialize " + languages + " from " + directory);
                api.TessBaseAPISetPageSegMode(handle, pageSegmentation);
                api.TessBaseAPISetImage(handle, pixels, width, height, 1, width);
                int recognized = api.TessBaseAPIRecognize(handle, null);
                if (recognized != 0) throw new IOException("Tesseract recognition failed with status " + recognized);

                String text = takeText(api, api.TessBaseAPIGetUTF8Text(handle), "text");
                String tsv = takeText(api, api.TessBaseAPIGetTsvText(handle, 0), "word locations");
                return new OcrResult(text.replace("\r\n", "\n").replace('\r', '\n'), width, height,
                        wordLocations(tsv, width, height));
            } finally {
                api.TessBaseAPIDelete(handle);
            }
        } catch (LinkageError failure) {
            throw new IOException("Unable to load or call the Tesseract native library", failure);
        } finally {
            Reference.reachabilityFence(pixels);
        }
    }

    private static ByteBuffer grayscale(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        if (width <= 0 || height <= 0 || (long) width * height > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Unsupported OCR image dimensions: " + width + "x" + height);
        }
        ByteBuffer pixels = ByteBuffer.allocateDirect(width * height);
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            image.getRGB(0, y, width, 1, row, 0, width);
            for (int pixel : row) {
                int alpha = pixel >>> 24;
                int red = (pixel >>> 16) & 255;
                int green = (pixel >>> 8) & 255;
                int blue = pixel & 255;
                int luminance = (299 * red + 587 * green + 114 * blue + 500) / 1000;
                int onWhite = (alpha * luminance + (255 - alpha) * 255 + 127) / 255;
                pixels.put((byte) onWhite);
            }
        }
        return pixels.flip();
    }

    private static String takeText(TessAPI api, Pointer value, String label) throws IOException {
        if (value == null) throw new IOException("Tesseract returned no " + label);
        try {
            return value.getString(0, UTF_8.name());
        } finally {
            api.TessDeleteText(value);
        }
    }

    private static List<OcrWord> wordLocations(String tsv, int width, int height) throws IOException {
        var words = new ArrayList<OcrWord>();
        for (String line : tsv.lines().toList()) {
            if (line.isEmpty() || line.startsWith("level\tpage_num\t")) continue;
            String[] fields = line.split("\t", 12);
            try {
                if (fields.length != 12) throw new IllegalArgumentException("expected twelve TSV fields");
                int level = Integer.parseInt(fields[0]);
                if (level < 1 || level > 5) throw new IllegalArgumentException("invalid TSV level");
                if (level != 5) continue;
                int left = Integer.parseInt(fields[6]);
                int top = Integer.parseInt(fields[7]);
                int boxWidth = Integer.parseInt(fields[8]);
                int boxHeight = Integer.parseInt(fields[9]);
                double score = Double.parseDouble(fields[10]);
                if (left < 0 || top < 0 || boxWidth < 1 || boxHeight < 1
                        || left + (long) boxWidth > width || top + (long) boxHeight > height
                        || !Double.isFinite(score) || score < 0 || score > 100 || fields[11].isEmpty()) {
                    throw new IllegalArgumentException("invalid word location or confidence");
                }
                words.add(new OcrWord(fields[11], left, top, boxWidth, boxHeight, score / 100));
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Invalid Tesseract TSV output: " + invalid.getMessage(), invalid);
            }
        }
        return words;
    }
}
