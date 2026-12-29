package escoria.operations.ocr;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.Word;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OcrRecognizeTest {
    @Test
    void blankPageUsesOnlyTheWordRecognitionPass() {
        var invocations = new AtomicInteger();
        var tesseract = new Tesseract() {
            @Override
            public List<Word> getWords(List<BufferedImage> images, int level) {
                invocations.incrementAndGet();
                return List.of();
            }

            @Override
            public String doOCR(BufferedImage image) {
                throw new AssertionError("Blank page must not start another OCR pass");
            }
        };
        var text = new StringBuilder();
        var boxes = new ArrayList<OcrRecognize.TextBox>();
        OcrRecognize.recognizePage(tesseract, new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), 1, text, boxes);
        assertEquals(1, invocations.get());
        assertEquals("", text.toString());
        assertEquals(List.of(), boxes);
    }
}
