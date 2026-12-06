package escoria.core.computer;

import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;

/** Shared PNG/JPEG acquisition for direct OCR input and the computer image Operation. */
public final class ImageFiles {
    private ImageFiles() {}

    public static BufferedImage read(Path path) throws IOException {
        if (!path.isAbsolute()) throw new IllegalArgumentException("Expected an absolute image path");
        try (ImageInputStream stream = ImageIO.createImageInputStream(path.toFile())) {
            if (stream == null) throw new IOException("Cannot open image: " + path);
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new IOException("Unrecognized PNG or JPEG image: " + path);
            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                if (!"PNG".equalsIgnoreCase(format) && !"JPEG".equalsIgnoreCase(format)
                        && !"JPG".equalsIgnoreCase(format)) {
                    throw new IOException("Unsupported image format " + format + ": " + path);
                }
                var warnings = new ArrayList<String>();
                reader.addIIOReadWarningListener((source, message) -> warnings.add(message));
                reader.setInput(stream, true, true);
                checkDimensions(reader.getWidth(0), reader.getHeight(0), path);
                BufferedImage image = reader.read(0);
                if (!warnings.isEmpty()) {
                    throw new IOException("Image decoding warning for " + path + ": " + warnings.getFirst());
                }
                checkDimensions(image.getWidth(), image.getHeight(), path);
                return image;
            } finally {
                reader.dispose();
            }
        }
    }

    private static void checkDimensions(int width, int height, Path path) throws IOException {
        if (width <= 0 || height <= 0 || (long) width * height > Integer.MAX_VALUE) {
            throw new IOException("Unrepresentable image dimensions " + width + "x" + height + ": " + path);
        }
    }
}
