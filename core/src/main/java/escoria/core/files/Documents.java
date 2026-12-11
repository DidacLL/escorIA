package escoria.core.files;

import escoria.callable.files.DocumentFormat;
import escoria.callable.files.DocumentPart;
import escoria.callable.files.DocumentTextInput;
import escoria.callable.files.DocumentTextResult;
import escoria.callable.files.PageImage;
import escoria.callable.files.ReadTextInput;
import escoria.callable.files.RenderPdfPageInput;
import escoria.callable.files.SourceRef;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.filter.MissingImageReaderException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.PageDrawer;
import org.apache.pdfbox.rendering.PageDrawerParameters;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.DataFormatException;

public final class Documents {
    private Documents() {}

    public static DocumentTextResult text(DocumentTextInput input) throws IOException {
        Path path = input.path();
        if (input.format() == DocumentFormat.PLAIN_TEXT && input.charset() == null) {
            throw new IllegalArgumentException("Plain text requires a charset");
        }
        if (input.format() != DocumentFormat.PLAIN_TEXT && input.charset() != null) {
            throw new IllegalArgumentException(input.format() + " text extraction requires a null charset");
        }
        return switch (input.format()) {
            case PLAIN_TEXT -> unpaginated(path, FileContents.readText(new ReadTextInput(path, input.charset())));
            case PDF -> pdfText(path);
            case DOCX -> unpaginated(path, docxText(path));
        };
    }

    private static DocumentTextResult unpaginated(Path path, String text) {
        return new DocumentTextResult(List.of(new DocumentPart(new SourceRef(path, null), text)));
    }

    private static DocumentTextResult pdfText(Path path) throws IOException {
        LocalFiles.requireRegularFile(path);
        try (PDDocument pdf = Loader.loadPDF(path.toFile())) {
            requireExtractionPermission(pdf);
            var parts = new ArrayList<DocumentPart>(pdf.getNumberOfPages());
            var stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setLineSeparator("\n");
            stripper.setPageStart("");
            stripper.setPageEnd("");
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                parts.add(new DocumentPart(new SourceRef(path, page), stripper.getText(pdf)));
            }
            return new DocumentTextResult(parts);
        } catch (IOException failure) {
            throw new IOException("Cannot extract PDF text from " + path + ": " + failure.getMessage(), failure);
        }
    }

    private static String docxText(Path path) throws IOException {
        LocalFiles.requireRegularFile(path);
        try (var stream = Files.newInputStream(path);
                var document = new XWPFDocument(stream);
                var extractor = new XWPFWordExtractor(document)) {
            extractor.setCloseFilesystem(false);
            return extractor.getText();
        } catch (IOException | RuntimeException failure) {
            throw new IOException("Cannot extract DOCX text from " + path + ": " + failure.getMessage(), failure);
        }
    }

    public static PageImage renderPdfPage(RenderPdfPageInput input) throws IOException {
        if (input.pageNumber() <= 0 || input.dpi() <= 0) {
            throw new IllegalArgumentException("PDF page number and DPI must be positive");
        }
        Path path = LocalFiles.requireRegularFile(input.path());
        try (PDDocument pdf = Loader.loadPDF(path.toFile())) {
            requireExtractionPermission(pdf);
            if (input.pageNumber() > pdf.getNumberOfPages()) {
                throw new IllegalArgumentException("PDF page " + input.pageNumber() + " is outside the "
                        + pdf.getNumberOfPages() + "-page document: " + path);
            }
            var image = new PageRenderer(pdf).renderImageWithDPI(input.pageNumber() - 1, input.dpi(), ImageType.RGB);
            return new PageImage(new SourceRef(path, input.pageNumber()), input.dpi(), image);
        } catch (IOException failure) {
            throw new IOException("Cannot render PDF page " + input.pageNumber() + " from " + path
                    + ": " + failure.getMessage(), failure);
        }
    }

    private static void requireExtractionPermission(PDDocument pdf) throws IOException {
        if (!pdf.getCurrentAccessPermission().canExtractContent()) {
            throw new IOException("PDF permissions prohibit content extraction");
        }
    }

    private static final class PageRenderer extends PDFRenderer {
        PageRenderer(PDDocument pdf) {
            super(pdf);
        }

        @Override
        protected PageDrawer createPageDrawer(PageDrawerParameters parameters) throws IOException {
            return new PageDrawer(parameters) {
                @Override
                protected void operatorException(Operator operator, List<COSBase> operands, IOException failure)
                        throws IOException {
                    // PDFBox otherwise logs some image failures and returns an incomplete raster.
                    if (failure instanceof MissingImageReaderException || failure.getCause() instanceof DataFormatException
                            || "Do".equals(operator.getName()) || "BI".equals(operator.getName())) {
                        throw failure;
                    }
                    super.operatorException(operator, operands, failure);
                }
            };
        }
    }

}
