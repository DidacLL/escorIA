package escoria.application;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Creates the documented owner-editable application settings on first application startup. */
public final class ApplicationConfiguration {
    private ApplicationConfiguration() {}

    /** Creates the documented {@code escoria.properties} template if absent without failing on existing malformed files. */
    public static void ensureTemplate(Path root) throws IOException {
        Path file = root.resolve("configuration").resolve("escoria.properties");
        if (Files.exists(file)) {
            return;
        }
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (var template = ApplicationConfiguration.class.getResourceAsStream("escoria.properties")) {
            if (template == null) throw new IOException("Missing bundled escoria.properties");
            Files.copy(template, file);
        } catch (FileAlreadyExistsException ignored) {
            // Another process or operation initialized the file first.
        }
    }

}
