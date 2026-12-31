package escoria.routines.document;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.operations.document.DocumentTextExtract;
import escoria.operations.ocr.OcrRecognize;
import escoria.operations.ocr.OcrRecognize.TextBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Standalone composed Routine that extracts native document text and selectively runs OCR
 * only on PDF pages lacking a native text layer.
 *
 * <p>Kept standalone rather than wrapped in a single-implementation family until multiple
 * interchangeable document-recognition strategies exist.
 */
@Describe(title = "Document Recognize", category = "Documents & Media", value = "Reads text directly from digital PDF/Word pages and automatically uses OCR only on scanned pages.")
public class DocumentRecognizeRoutine
        extends Routine<DocumentRecognizeRoutine.Input, DocumentRecognizeRoutine.Result> {

    @Describe("PDF or Word (.docx) file to read and optional OCR language for scanned pages.")
    public record Input(
        @Describe("Path to the PDF or Word (.docx) file to read.") String filePath,
        @Describe("Optional OCR language code for scanned pages (for example eng, cat, spa); leave blank to use default.") String language
    ) {}

    public record RecognizedPage(int page, String text, boolean hasNativeText, List<TextBox> boxes) {}

    public record Result(List<RecognizedPage> pages) {}

    public DocumentRecognizeRoutine(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.filePath() == null || input.filePath().isBlank()) {
            throw new IllegalArgumentException("filePath is required.");
        }
        DocumentTextExtract.Result extracted = core.run(DocumentTextExtract.class,
                new DocumentTextExtract.Input(input.filePath())).await();
        boolean pdf = input.filePath().toLowerCase(Locale.ROOT).endsWith(".pdf");
        if (pdf && extracted.pages().size() > 1
                && extracted.pages().stream().noneMatch(DocumentTextExtract.PageText::hasNativeText)) {
            return recognizeScannedDocument(input, extracted.pages().size());
        }
        var pages = new ArrayList<RecognizedPage>();
        for (var page : extracted.pages()) {
            if (page.hasNativeText() || !pdf) {
                pages.add(new RecognizedPage(page.page(), page.text(), page.hasNativeText(), List.of()));
            } else {
                // Only invoke Tesseract on scanned/image-only PDF pages to avoid redundant OCR work.
                OcrRecognize.Result recognized = core.run(OcrRecognize.class,
                        new OcrRecognize.Input(input.filePath(), input.language(), page.page())).await();
                pages.add(new RecognizedPage(page.page(), recognized.text(), false, recognized.boxes()));
            }
        }
        return new Result(List.copyOf(pages));
    }

    private Result recognizeScannedDocument(Input input, int pageCount) {
        // The existing all-pages OCR mode opens and renders this PDF once.
        OcrRecognize.Result recognized = core.run(OcrRecognize.class,
            new OcrRecognize.Input(input.filePath(), input.language())).await();
        String[] texts = recognized.text().split("\f", -1);
        if (texts.length != pageCount) {
            throw new IllegalStateException("OCR returned a different number of pages than the document.");
        }
        var boxesByPage = recognized.boxes().stream().collect(Collectors.groupingBy(TextBox::page));
        var pages = new ArrayList<RecognizedPage>(pageCount);
        for (int i = 0; i < pageCount; i++) {
            int page = i + 1;
            pages.add(new RecognizedPage(page, texts[i], false,
                List.copyOf(boxesByPage.getOrDefault(page, List.of()))));
        }
        return new Result(List.copyOf(pages));
    }
}
