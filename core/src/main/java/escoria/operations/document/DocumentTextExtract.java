package escoria.operations.document;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.protocol.InputHint;
import escoria.core.Operation;
import escoria.toolkit.Documents;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Extracts native document text without performing OCR. */
@Describe(title = "Document Text Extract", advanced = true, value = "Reads embedded text directly from a PDF or Word (.docx) file without scanning images.")
public class DocumentTextExtract extends Operation<DocumentTextExtract.Input, DocumentTextExtract.Result> {
    @Describe("Path to a PDF or DOCX document on disk.")
    public record Input(@Describe(value = "Path to the PDF or DOCX file.", inputHint = InputHint.FILE) String filePath) {}
    /** Page numbers are one-based; DOCX uses one logical unit, not rendered pagination. */
    public record PageText(int page, String text, boolean hasNativeText) {}
    public record Result(List<PageText> pages) {}

    public DocumentTextExtract(Core core) { super(core); }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.filePath() == null || input.filePath().isBlank()) {
            throw new IllegalArgumentException("filePath is required.");
        }
        Path path = Path.of(input.filePath());
        if (!Files.isRegularFile(path)) {
            throw new IllegalArgumentException("File not found: " + path);
        }
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        boolean pdf = name.endsWith(".pdf");
        if (!pdf && !name.endsWith(".docx")) {
            throw new IllegalArgumentException("Expected a PDF or DOCX document.");
        }
        // A newly created document may be visible before its writer finishes the PDF or ZIP.
        // Parse immediately on the normal path. Bound retries and let stopping the Run interrupt them.
        for (long delayMillis = 250; ; delayMillis *= 2) {
            try {
                if (pdf) {
                    return readPdf(path);
                }
                return new Result(List.of(pageText(1, Documents.readDocx(path))));
            } catch (IOException failure) {
                if (delayMillis > 2_000 || !Files.isRegularFile(path)) {
                    throw new UncheckedIOException("Cannot extract native document text: " + path, failure);
                }
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while reading " + path, stopped);
                }
            }
        }
    }

    private static Result readPdf(Path path) throws IOException {
        try (var document = Loader.loadPDF(path.toFile())) {
            int pageCount = document.getNumberOfPages();
            var pages = new ArrayList<PageText>(pageCount);
            for (int page = 1; page <= pageCount; page++) {
                pages.add(pageText(page, ""));
            }
            var pageWriter = new StringWriter();
            var stripper = new PDFTextStripper() {
                @Override
                protected void endPage(PDPage page) throws IOException {
                    super.endPage(page);
                    int number = getCurrentPageNo();
                    pages.set(number - 1, pageText(number, pageWriter.toString()));
                    pageWriter.getBuffer().setLength(0);
                }
            };
            // Process the page tree once. PDFBox skips pages with no content stream,
            // whose empty results remain at their original positions in the list.
            stripper.writeText(document, pageWriter);
            return new Result(List.copyOf(pages));
        }
    }

    private static PageText pageText(int page, String text) {
        return new PageText(page, text, !text.isBlank());
    }
}
