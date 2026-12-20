package escoria.routines;

import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.DocumentRecognize;
import escoria.operations.document.DocumentTextExtract;
import escoria.operations.ocr.OcrRecognize;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Recognizes native document text and falls back to OCR on textless PDF pages. */
public class DocumentRecognizeRoutine extends Routine<DocumentRecognize.Input, DocumentRecognize.Result>
        implements DocumentRecognize {
    public DocumentRecognizeRoutine(Core core) { super(core); }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.filePath() == null || input.filePath().isBlank()) {
            throw new IllegalArgumentException("filePath is required.");
        }
        DocumentTextExtract.Result extracted = core.run(DocumentTextExtract.class,
                new DocumentTextExtract.Input(input.filePath())).await();
        boolean pdf = input.filePath().toLowerCase(Locale.ROOT).endsWith(".pdf");
        var pages = new ArrayList<RecognizedPage>();
        for (var page : extracted.pages()) {
            if (page.hasNativeText() || !pdf) {
                pages.add(new RecognizedPage(page.page(), page.text(), page.hasNativeText(), List.of()));
            } else {
                OcrRecognize.Result recognized = core.run(OcrRecognize.class,
                        new OcrRecognize.Input(input.filePath(), input.language(), page.page())).await();
                pages.add(new RecognizedPage(page.page(), recognized.text(), false, recognized.boxes()));
            }
        }
        return new Result(List.copyOf(pages));
    }
}
