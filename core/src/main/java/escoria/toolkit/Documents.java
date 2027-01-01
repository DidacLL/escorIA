package escoria.toolkit;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import com.sun.nio.file.ExtendedOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.EmptyFileException;
import org.apache.poi.UnsupportedFileFormatException;
import org.apache.poi.ooxml.POIXMLException;
import org.apache.poi.openxml4j.exceptions.OpenXML4JRuntimeException;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

/**
 * Optional Developer Toolkit helper for reading local documents (plain text, PDF, DOCX)
 * and splitting long text into passages. Use directly from Operations or Routines.
 */
public final class Documents {

    private Documents() {}

    /** Reads text from a local file, dispatching by extension ({@code .pdf}, {@code .docx}, or UTF-8 text). */
    public static String read(Path path) throws IOException {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".pdf")) {
            return readPdf(path);
        }
        if (name.endsWith(".docx")) {
            return readDocx(path);
        }
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * Opens a source for document extraction. On Windows, the read handle excludes writers
     * and file replacement until closed, waiting briefly if a producer still has the file open.
     * Other platforms use their ordinary read semantics.
     */
    public static SeekableByteChannel openReadableSource(Path path) throws IOException {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            return Files.newByteChannel(path, StandardOpenOption.READ);
        }
        for (long delayMillis = 250; ; delayMillis *= 2) {
            try {
                return Files.newByteChannel(path, StandardOpenOption.READ,
                    ExtendedOpenOption.NOSHARE_WRITE, ExtendedOpenOption.NOSHARE_DELETE);
            } catch (IOException failure) {
                if (delayMillis > 2_000 || !Files.isRegularFile(path)) throw failure;
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    throw new java.io.InterruptedIOException("Interrupted while opening " + path);
                }
            }
        }
    }

    /** Reads UTF-8 text through the already-open source, preserving its file-sharing semantics. */
    public static String readText(SeekableByteChannel source) throws IOException {
        var text = new StringWriter();
        Channels.newReader(source, StandardCharsets.UTF_8.newDecoder(), -1).transferTo(text);
        return text.toString();
    }

    /** Extracts native text from a local PDF file using Apache PDFBox. */
    public static String readPdf(Path path) throws IOException {
        try (var document = Loader.loadPDF(path.toFile())) {
            return new PDFTextStripper().getText(document);
        }
    }

    /** Extracts text from a local DOCX file using Apache POI. */
    public static String readDocx(Path path) throws IOException {
        try (InputStream stream = Files.newInputStream(path);
             var document = new XWPFDocument(stream);
             var extractor = new XWPFWordExtractor(document)) {
            return extractor.getText();
        } catch (EmptyFileException | UnsupportedFileFormatException | POIXMLException
                 | OpenXML4JRuntimeException invalid) {
            throw new IOException("Cannot read DOCX: " + path, invalid);
        }
    }

    /** Splits text into non-blank chunks of at most {@code maxChars} UTF-16 units, keeping paragraphs and surrogate pairs intact when possible. */
    public static List<String> chunk(String text, int maxChars) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        if (maxChars <= 0) {
            throw new IllegalArgumentException("Chunk length must be positive.");
        }
        int limit = maxChars;
        var chunks = new ArrayList<String>();
        var current = new StringBuilder();
        for (String paragraph : text.split("\\R\\s*\\R")) {
            String trimmed = paragraph.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (current.length() > 0 && current.length() + trimmed.length() + 2 > limit) {
                chunks.add(current.toString());
                current.setLength(0);
            }
            if (trimmed.length() <= limit) {
                if (current.length() > 0) {
                    current.append("\n\n");
                }
                current.append(trimmed);
            } else {
                for (int start = 0; start < trimmed.length();) {
                    int end = start + Math.min(limit, trimmed.length() - start);
                    if (end < trimmed.length() && !Character.isWhitespace(trimmed.charAt(end))) {
                        // Prefer the last word boundary within the passage limit. A single word
                        // longer than the limit still has to be split.
                        int boundary = end;
                        while (boundary > start && !Character.isWhitespace(trimmed.charAt(boundary - 1))) {
                            boundary--;
                        }
                        if (boundary > start && !trimmed.substring(start, boundary).isBlank()) {
                            end = boundary;
                        }
                    }
                    if (end < trimmed.length() && Character.isSurrogatePair(trimmed.charAt(end - 1), trimmed.charAt(end))) {
                        end += end - start == 1 ? 1 : -1;
                    }
                    String piece = trimmed.substring(start, end);
                    if (!piece.isBlank()) chunks.add(piece);
                    start = end;
                }
            }
        }
        if (current.length() > 0) {
            chunks.add(current.toString());
        }
        return chunks;
    }
}
