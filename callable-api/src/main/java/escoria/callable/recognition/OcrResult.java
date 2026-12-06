package escoria.callable.recognition;

import java.util.List;
import java.util.Objects;

public record OcrResult(String text, int imageWidth, int imageHeight, List<OcrWord> words) {
    public OcrResult {
        Objects.requireNonNull(text, "text");
        words = List.copyOf(words);
    }
}
