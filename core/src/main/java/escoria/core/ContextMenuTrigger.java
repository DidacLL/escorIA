package escoria.core;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * {@link Trigger} that registers an owner-configured entry in the OS file manager's right-click
 * context menu via {@link ContextMenuRegistry} and passes the clicked file or directory path to
 * its bound {@link Operation} or {@link Routine}.
 */
@Describe(
    title = "Context Menu Trigger",
    value = "Adds an OS file manager right-click menu entry for files, folders, or folder backgrounds. Passes the selected path directly or as filePath on a matching record input."
)
public class ContextMenuTrigger extends Trigger {

    public enum Target {
        FILES,
        DIRECTORIES,
        DIRECTORY_BACKGROUND,
        FILES_AND_DIRECTORIES
    }

    @Describe(
        title = "Context Menu Configuration",
        value = "Menu label, target surface, and optional file extensions."
    )
    public record Config(
        @Describe("Text label shown in the right-click context menu.")
        String label,
        @Describe("Where the context menu entry appears (FILES, DIRECTORIES, DIRECTORY_BACKGROUND, or FILES_AND_DIRECTORIES).")
        Target target,
        @Describe("Optional case-insensitive file extensions for file targets (e.g. pdf, .docx); empty matches all files.")
        List<String> extensions
    ) {}

    private final String label;
    private final Target target;
    private final List<String> normalizedExtensions;

    public ContextMenuTrigger(
        Core core,
        UUID id,
        String name,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled,
        Config config
    ) {
        super(core, id, name, operationClass, input, enabled, config);
        if (config == null || config.label() == null || config.label().isBlank()) {
            throw new IllegalArgumentException("ContextMenuTrigger requires a non-blank label");
        }
        this.label = config.label().strip();
        this.target = config.target() == null ? Target.FILES : config.target();
        this.normalizedExtensions = normalizeExtensions(config.extensions());
    }

    public String getLabel() {
        return label;
    }

    public Target getTarget() {
        return target;
    }

    public List<String> getNormalizedExtensions() {
        return normalizedExtensions;
    }

    @Override
    protected void onEnable() throws IOException {
        core.getContextMenuRegistry().register(getId(), label, target, normalizedExtensions, core.getRoot());
    }

    @Override
    protected void onDisable() {
        core.getContextMenuRegistry().unregister(getId());
    }

    @Override
    protected void onShutdown() {
        // Keep enabled OS context menu entries registered across Core restarts so clicking
        // one can launch headless Core and run the bound Routine immediately.
    }

    @Override
    Run onManualActivation(Object eventData) {
        if (eventData instanceof String selectedPath && !selectedPath.isBlank()) {
            Class<?> inputType = core.getOperations().get(getOperationClass().getName()).inputType();
            if (inputType.isRecord() && Arrays.stream(inputType.getRecordComponents())
                    .anyMatch(component -> component.getName().equals("filePath"))) {
                return fireAndReturnRun(Map.of("filePath", selectedPath));
            }
            return fireAndReturnRun(selectedPath);
        }
        return fireAndReturnRun(eventData);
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
