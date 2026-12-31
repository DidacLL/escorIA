package escoria.routines.document;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.protocol.InputHint;
import escoria.operations.knowledge.KnowledgeStore;
import escoria.toolkit.Documents;
import escoria.toolkit.IndexedTextStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Everyday-assistance Routine that ingests a local document (PDF, DOCX, or UTF-8 text/Markdown),
 * extracts text (using {@link DocumentRecognizeRoutine} with selective OCR fallback on scanned PDF
 * pages), chunks long content via {@link Documents#chunk(String, int)}, and indexes every chunk
 * into a searchable Routine-owned knowledge area in one transaction.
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
        try {
            // Identify the source by its actual filesystem path, including case on Windows.
            path = path.toRealPath();
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot resolve document: " + path, failure);
        }

        String area = (input.area() == null || input.area().isBlank())
            ? DEFAULT_AREA
            : input.area().strip();
        int chunkChars = input.maxChunkChars() == null ? DEFAULT_CHUNK_CHARS : input.maxChunkChars();
        if (chunkChars <= 0) throw new IllegalArgumentException("Chunk size must be positive.");

        String fileName = path.getFileName().toString();
        String lower = fileName.toLowerCase(Locale.ROOT);
        String extractedText;
        boolean usedOcr = false;

        try (var source = Documents.openReadableSource(path)) {
            var before = Files.readAttributes(path, BasicFileAttributes.class);
            if (lower.endsWith(".pdf") || lower.endsWith(".docx")) {
                DocumentRecognizeRoutine.Result recognized = core.run(
                    DocumentRecognizeRoutine.class,
                    new DocumentRecognizeRoutine.Input(path.toString(), input.language())
                ).await();
                var joined = new StringBuilder();
                for (var page : recognized.pages()) {
                    if (lower.endsWith(".pdf") && !page.hasNativeText()) {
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
                extractedText = Documents.readText(source);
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

            // File sharing is platform-dependent. Reject an observed change before replacing
            // retained information. Keep the read reservation until that replacement commits.
            var after = Files.readAttributes(path, BasicFileAttributes.class);
            if (before.size() != after.size() || !before.lastModifiedTime().equals(after.lastModifiedTime())
                    || !Objects.equals(before.fileKey(), after.fileKey())) {
                throw new IOException("Document changed during extraction: " + path);
            }
            var texts = new ArrayList<IndexedTextStore.Text>(chunks.size());
            for (int i = 0; i < chunks.size(); i++) {
                String title = chunks.size() == 1 ? fileName : fileName + " (part " + (i + 1) + "/" + chunks.size() + ")";
                texts.add(new IndexedTextStore.Text(title, chunks.get(i), tags));
            }
            KnowledgeStore.open(core.getRoot(), area).replaceSource(path.toString(), texts);
            return new Result(path.toString(), area, fileName, chunks.size(),
                extractedText == null ? 0 : extractedText.length(), usedOcr);
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot read document: " + failure.getMessage(), failure);
        }
    }

    private static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot + 1 >= fileName.length()) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
