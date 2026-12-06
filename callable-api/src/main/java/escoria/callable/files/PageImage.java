package escoria.callable.files;

import java.awt.image.BufferedImage;
import java.util.Objects;

public record PageImage(SourceRef source, int dpi, BufferedImage image) {
    public PageImage {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(image, "image");
    }
}
