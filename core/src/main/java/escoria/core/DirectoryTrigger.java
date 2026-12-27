package escoria.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * {@link Trigger} that fires its bound {@link Operation} whenever a matching file is created
 * inside a configured directory.
 *
 * <p>Relative directory paths are resolved against {@link Core#getRoot()}. When enabled, the
 * target directory is created if absent and registered with {@link Core}'s shared
 * {@link DirectoryWatcher}.
 */
@Describe(
    title = "Directory Trigger",
    value = "Watches a directory for newly created files. Supplies the arriving path directly, or as the named filePath of a matching record input."
)
public class DirectoryTrigger extends Trigger {

    /**
     * Configuration for a {@link DirectoryTrigger}.
     *
     * @param directory  directory path to watch (absolute or relative to Core root)
     * @param extensions optional file extensions to match case-insensitively (empty matches all files)
     */
    @Describe(
        title = "Directory Configuration",
        value = "Directory path and optional filename extensions to observe."
    )
    public record Config(
        @Describe("Directory path to watch (absolute or relative to Core root).")
        String directory,
        @Describe("Optional case-insensitive file extensions (e.g. pdf, .docx); empty matches all files.")
        List<String> extensions
    ) {}

    private final Path directory;
    private final List<String> normalizedExtensions;

    /**
     * Constructs a {@code DirectoryTrigger}.
     *
     * @param core           resident Core instance
     * @param id             unique Trigger identifier
     * @param name           owner-facing Trigger name
     * @param operationClass concrete {@link Operation} class to execute when a matching file arrives
     * @param input          optional configured Operation input (may be {@code null})
     * @param enabled        initial activation flag
     * @param config         directory watch configuration
     */
    public DirectoryTrigger(
        Core core,
        UUID id,
        String name,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled,
        Config config
    ) {
        super(core, id, name, operationClass, input, enabled, config);
        if (config == null || config.directory() == null || config.directory().isBlank()) {
            throw new IllegalArgumentException("DirectoryTrigger requires a non-blank directory");
        }
        this.directory = core.getRoot().resolve(config.directory().strip()).toAbsolutePath().normalize();
        this.normalizedExtensions = normalizeExtensions(config.extensions());
    }

    /** Returns the resolved, normalized directory path watched by this Trigger. */
    public Path getDirectory() {
        return directory;
    }

    /** Returns normalized lowercase extensions (with leading dot), or empty if all files match. */
    public List<String> getNormalizedExtensions() {
        return normalizedExtensions;
    }

    @Override
    protected void onEnable() throws IOException {
        if (Files.exists(directory) && !Files.isDirectory(directory)) {
            throw new IOException("Watched path exists and is not a directory: " + directory);
        }
        Files.createDirectories(directory);
        core.getDirectoryWatcher().register(directory, this);
    }

    @Override
    protected void onDisable() {
        core.getDirectoryWatcher().unregister(directory, this);
    }

    void onFileCreated(Path file) {
        if (!isEnabled()) {
            return;
        }
        if (matchesExtension(file)) {
            Class<?> inputType = core.getOperations().get(getOperationClass().getName()).inputType();
            // Directory arrivals provide a named filePath to compound inputs. This avoids assigning
            // an arriving path to an unrelated empty field (such as an optional language).
            if (inputType.isRecord() && Arrays.stream(inputType.getRecordComponents())
                    .anyMatch(component -> component.getName().equals("filePath"))) {
                fire(Map.of("filePath", file.toString()));
            } else {
                fire(file.toString());
            }
        }
    }

    private boolean matchesExtension(Path file) {
        if (normalizedExtensions.isEmpty()) {
            return true;
        }
        String fileName = file.getFileName().toString().toLowerCase(Locale.ROOT);
        for (String ext : normalizedExtensions) {
            if (fileName.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> normalizeExtensions(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        var result = new ArrayList<String>(raw.size());
        for (String ext : raw) {
            if (ext == null || ext.isBlank()) {
                continue;
            }
            String cleaned = ext.strip().toLowerCase(Locale.ROOT);
            if (!cleaned.startsWith(".")) {
                cleaned = "." + cleaned;
            }
            if (!result.contains(cleaned)) {
                result.add(cleaned);
            }
        }
        return List.copyOf(result);
    }
}
