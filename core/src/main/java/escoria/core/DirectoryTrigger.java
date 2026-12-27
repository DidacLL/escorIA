package escoria.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import escoria.protocol.ApplicationPaths;

/**
 * Trigger fired when a new regular file arrives in a configured directory.
 * Shares Core's instance-scoped lazy {@link java.nio.file.WatchService} pool in {@link TriggerRegistry}.
 */
@Describe(
    title = "Directory Trigger",
    value = "Fires when a new file matching optional extensions arrives in a watched directory."
)
public final class DirectoryTrigger extends Trigger<DirectoryTrigger.Config> {

    @Describe("Directory path to watch and optional file extension filters.")
    public record Config(
        @Describe("Absolute directory path or path relative to the escorIA root.") String directory,
        @Describe("Optional extensions such as .pdf or .docx; leave empty for all files.") List<String> extensions
    ) {
        public Config {
            if (directory == null || directory.isBlank()) {
                throw new IllegalArgumentException("DirectoryTrigger requires a non-blank directory.");
            }
            directory = directory.strip();
            extensions = extensions == null ? List.of() : List.copyOf(extensions);
        }
    }

    private final Path resolvedDirectory;
    private final List<String> normalizedExtensions;
    private volatile AutoCloseable registration;

    public DirectoryTrigger(Core core, Binding binding, Config config) {
        super(core, binding, Objects.requireNonNull(config, "DirectoryTrigger requires a Config."));
        this.resolvedDirectory = ApplicationPaths.ROOT
            .resolve(config.directory())
            .toAbsolutePath()
            .normalize();
        this.normalizedExtensions = config.extensions().stream()
            .filter(Objects::nonNull)
            .map(ext -> ext.strip().toLowerCase(Locale.ROOT))
            .filter(ext -> !ext.isEmpty())
            .map(ext -> ext.startsWith(".") ? ext : "." + ext)
            .toList();
    }

    public Path getResolvedDirectory() {
        return resolvedDirectory;
    }

    @Override
    protected void start(TriggerRegistry registry) throws Exception {
        close();
        Files.createDirectories(resolvedDirectory);
        registration = registry.registerDirectoryWatch(resolvedDirectory, this::onFileCreated);
    }

    private void onFileCreated(Path file) {
        if (!Files.isRegularFile(file)) {
            return;
        }
        if (!normalizedExtensions.isEmpty()) {
            String lower = file.getFileName().toString().toLowerCase(Locale.ROOT);
            boolean matched = normalizedExtensions.stream().anyMatch(lower::endsWith);
            if (!matched) {
                return;
            }
        }
        fire(file.toString());
    }

    @Override
    public void close() throws Exception {
        AutoCloseable current = registration;
        registration = null;
        if (current != null) {
            current.close();
        }
    }
}
