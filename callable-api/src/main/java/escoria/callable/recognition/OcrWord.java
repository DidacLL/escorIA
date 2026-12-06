package escoria.callable.recognition;

import java.util.Objects;

public record OcrWord(String text, int left, int top, int width, int height, Double confidence) {
    public OcrWord {
        Objects.requireNonNull(text, "text");
    }
}
