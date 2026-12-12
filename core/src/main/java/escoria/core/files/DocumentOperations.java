package escoria.core.files;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.files.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public final class DocumentOperations {
    private DocumentOperations() {}

    public static final class Read extends Operation<DocumentTextInput, DocumentTextResult> {
        public Read(RuntimeBindings bindings) { super(bindings); }

        @Override
        protected DocumentTextResult execute(DocumentTextInput input) throws IOException {
            if ((input.format() == DocumentFormat.PLAIN_TEXT) != (input.charset() != null)) {
                throw new IllegalArgumentException("Supply a charset for plain text and null for PDF or DOCX");
            }
            return switch (input.format()) {
                case PLAIN_TEXT -> unpaginated(input, FileOperations.readText(input.path(), input.charset()));
                case PDF -> pdfText(input);
                case DOCX -> docxText(input);
            };
        }

        private DocumentTextResult unpaginated(DocumentTextInput input, String text) {
            return new DocumentTextResult(List.of(new DocumentPart(new SourceRef(input.path(), null), text)));
        }

        private DocumentTextResult docxText(DocumentTextInput input) throws IOException {
            try (var stream = Files.newInputStream(FileOperations.regular(input.path()));
                 var document = new XWPFDocument(stream);
                 var extractor = new XWPFWordExtractor(document)) {
                return unpaginated(input, extractor.getText());
            }
        }

        private DocumentTextResult pdfText(DocumentTextInput input) throws IOException {
            var result = new ArrayList<DocumentPart>();
            try (var document = Loader.loadPDF(FileOperations.regular(input.path()).toFile())) {
                for (int page = 1; page <= document.getNumberOfPages(); page++) {
                    var stripper = new PDFTextStripper();
                    stripper.setSortByPosition(true);
                    stripper.setStartPage(page);
                    stripper.setEndPage(page);
                    stripper.setLineSeparator("\n");
                    stripper.setPageStart("");
                    stripper.setPageEnd("\n");
                    String text = stripper.getText(document);
                    result.add(new DocumentPart(new SourceRef(input.path(), page), text));
                }
            }
            return new DocumentTextResult(result);
        }
    }

    public static final class RenderPage extends Operation<RenderPdfPageInput, PageImage> {
        public RenderPage(RuntimeBindings bindings) { super(bindings); }

        @Override
        protected PageImage execute(RenderPdfPageInput input) throws IOException {
            try (var document = Loader.loadPDF(FileOperations.regular(input.path()).toFile())) {
                if (input.pageNumber() <= 0 || input.pageNumber() > document.getNumberOfPages() || input.dpi() <= 0) {
                    throw new IllegalArgumentException("Expected an existing one-based PDF page and positive DPI");
                }
                var image = new PDFRenderer(document)
                        .renderImageWithDPI(input.pageNumber() - 1, input.dpi(), ImageType.RGB);
                return new PageImage(new SourceRef(input.path(), input.pageNumber()), input.dpi(), image);
            }
        }
    }
}
