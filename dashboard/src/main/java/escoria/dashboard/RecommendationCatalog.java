package escoria.dashboard;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import tools.jackson.databind.json.JsonMapper;

/** Reads the owner's recommendations, installing the packaged defaults on first use. */
final class RecommendationCatalog {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private RecommendationCatalog() {}

    static <T> T read(Path file, Class<T> type) throws IOException {
        if (Files.notExists(file)) initialize(file);
        try (var input = Files.newInputStream(file)) {
            return JSON.readValue(input, type);
        } catch (RuntimeException malformed) {
            throw new IOException("Invalid recommendations in " + file, malformed);
        }
    }

    private static void initialize(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        try (var template = RecommendationCatalog.class.getResourceAsStream(file.getFileName().toString())) {
            if (template == null) throw new IOException("Missing bundled " + file.getFileName());
            Path temporary = Files.createTempFile(file.getParent(), ".recommendations-", ".tmp");
            try {
                Files.copy(template, temporary, StandardCopyOption.REPLACE_EXISTING);
                try {
                    Files.move(temporary, file);
                } catch (FileAlreadyExistsException alreadyInitialized) {
                    // A concurrent setup or the owner supplied the file first.
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
    }
}
