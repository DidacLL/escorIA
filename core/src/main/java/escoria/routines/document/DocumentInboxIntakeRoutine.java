package escoria.routines.document;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.protocol.InputHint;
import escoria.routines.knowledge.KnowledgeRememberRoutine;
import escoria.toolkit.Documents;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Everyday-assistance Routine that ingests a local document (PDF, DOCX, or UTF-8 text/Markdown),
 * extracts text (using {@link DocumentRecognizeRoutine} with selective OCR fallback on scanned PDF
 * pages), chunks long content via {@link Documents#chunk(String, int)}, and indexes every chunk
 * into a searchable Routine-owned knowledge area via {@link KnowledgeRememberRoutine}.
 *
 * <p>Its {@code filePath} input field matches {@code DirectoryTrigger} and {@code ContextMenuTrigger}
 * directly, enabling zero-boilerplate folder-inbox automation.
 */
@Describe(
    title = "Document Inbox Intake",
    category = "Documents & Media",
    value = "Extracts text from a PDF, DOCX, or text file (with OCR fallback for scanned PDFs) and indexes chunks into a searchable knowledge area."
)
public class DocumentInboxIntakeRoutine
        extends Routine<DocumentInboxIntakeRoutine.Input, DocumentInboxIntakeRoutine.Result> {

    public static final String DEFAULT_AREA = "documents";
    private static final int DEFAULT_CHUNK_CHARS = 1_800;
    private static final int MIN_CHUNK_CHARS = 250;
    private static final int MAX_CHUNK_CHARS = 8_000;

    @Describe("Document file path and optional target knowledge area, OCR language, tags, and chunk size.")
    public record Input(
        @Describe(value = "Path to the PDF, DOCX, or UTF-8 text file to ingest.", inputHint = InputHint.FILE)
        String filePath,
        @Describe(value = "Optional knowledge area name (defaults to 'documents').", inputHint = InputHint.SHORT_TEXT)
        String area,
        @Describe(value = "Optional Tesseract language code for scanned PDF pages (for example eng, cat, spa).", inputHint = InputHint.SHORT_TEXT)
        String language,
        @Describe("Optional extra tags applied to indexed chunks.")
        List<String> tags,
        @Describe("Optional maximum characters per indexed chunk (defaults to 1800).")
        Integer maxChunkChars
    ) {
        public Input(String filePath) {
            this(filePath, null, null, List.of(), null);
        }
    }

    @Describe("Summary of the ingested document and number of indexed chunks.")
    public record Result(
        String filePath,
        String area,
        String documentTitle,
        int chunksIndexed,
        int charactersExtracted,
        boolean usedOcr
    ) {}

    public DocumentInboxIntakeRoutine(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.filePath() == null || input.filePath().isBlank()) {
            throw new IllegalArgumentException("filePath is required.");
        }
        Path path = Path.of(input.filePath().strip()).toAbsolutePath().normalize();
        if (!Files.isRegularFile(path)) {
            throw new IllegalArgumentException("Document file not found: " + path);
        }

        String area = (input.area() == null || input.area().isBlank())
            ? DEFAULT_AREA
            : input.area().strip();
        int chunkChars = input.maxChunkChars() == null
            ? DEFAULT_CHUNK_CHARS
            : Math.clamp(input.maxChunkChars(), MIN_CHUNK_CHARS, MAX_CHUNK_CHARS);

        String fileName = path.getFileName().toString();
        String lower = fileName.toLowerCase(Locale.ROOT);
        String extractedText;
        boolean usedOcr = false;

        if (lower.endsWith(".pdf") || lower.endsWith(".docx")) {
            DocumentRecognizeRoutine.Result recognized = core.run(
                DocumentRecognizeRoutine.class,
                new DocumentRecognizeRoutine.Input(path.toString(), input.language())
            ).await();
            var joined = new StringBuilder();
            for (var page : recognized.pages()) {
                if (!page.hasNativeText()) {
                    usedOcr = true;
                }
                if (page.text() != null && !page.text().isBlank()) {
                    if (!joined.isEmpty()) {
                        joined.append("\n\n");
                    }
                    joined.append(page.text().strip());
                }
            }
            extractedText = joined.toString();
        } else {
            try {
                extractedText = Documents.read(path);
            } catch (IOException failure) {
                throw new UncheckedIOException("Cannot read document: " + path, failure);
            }
        }

        if (extractedText == null || extractedText.isBlank()) {
            return new Result(path.toString(), area, fileName, 0, 0, usedOcr);
        }

        List<String> chunks = Documents.chunk(extractedText, chunkChars);
        var tags = new ArrayList<String>();
        tags.add("document");
        String ext = extensionOf(fileName);
        if (!ext.isEmpty()) {
            tags.add(ext);
        }
        if (input.tags() != null) {
            tags.addAll(input.tags());
        }

        int totalChunks = chunks.size();
        for (int i = 0; i < totalChunks; i++) {
            String title = totalChunks == 1
                ? fileName
                : fileName + " (part " + (i + 1) + "/" + totalChunks + ")";
            core.run(
                KnowledgeRememberRoutine.class,
                new KnowledgeRememberRoutine.Input(area, title, chunks.get(i), path.toString(), List.copyOf(tags))
            ).await();
        }

        return new Result(path.toString(), area, fileName, totalChunks, extractedText.length(), usedOcr);
    }

    private static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot + 1 >= fileName.length()) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
