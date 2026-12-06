package escoria.callable.recognition;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Objects;

public record OcrInput(BufferedImage image, List<String> languageTags, OcrLayout layout) {
    public OcrInput {
        Objects.requireNonNull(image, "image");
        languageTags = List.copyOf(languageTags);
        Objects.requireNonNull(layout, "layout");
    }
}
