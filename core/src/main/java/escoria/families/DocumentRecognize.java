package escoria.families;

import escoria.core.Family;
import escoria.operations.ocr.OcrRecognize.TextBox;
import java.util.List;

public interface DocumentRecognize extends Family<DocumentRecognize.Input, DocumentRecognize.Result> {
    record Input(String filePath, String language) {}
    record RecognizedPage(int page, String text, boolean hasNativeText, List<TextBox> boxes) {}
    record Result(List<RecognizedPage> pages) {}
}
