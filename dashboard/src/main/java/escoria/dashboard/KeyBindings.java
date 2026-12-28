package escoria.dashboard;

import escoria.protocol.ApplicationPaths;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Editable Dashboard shortcuts persisted in {@code dashboard.properties} under
 * {@link ApplicationPaths#CONFIGURATION}. Core remains completely independent of these bindings.
 */
final class KeyBindings {

    static final String INSERT_BY_TITLE = "routineEditor.insertByTitle";
    static final String SUGGESTIONS = "routineEditor.suggestions";

    static final String DEFAULT_INSERT_BY_TITLE = "Ctrl+Insert";
    static final String DEFAULT_SUGGESTIONS = "Ctrl+Space";

    static final Path DEFAULT_FILE = ApplicationPaths.CONFIGURATION.resolve("dashboard.properties");

    private static final Map<String, String> DEFAULTS = new LinkedHashMap<>();
    static {
        DEFAULTS.put(INSERT_BY_TITLE, DEFAULT_INSERT_BY_TITLE);
        DEFAULTS.put(SUGGESTIONS, DEFAULT_SUGGESTIONS);
    }

    private static final String TEMPLATE = """
        # Dashboard settings
        # Local preferences and editor keybindings for the escorIA Dashboard.
        #
        # --- Routine Code Editor ---
        # Insert Operation or Routine by title: Dashboard-only shortcut inside the Routine editor to search and insert a call by title. (shortcut)
        routineEditor.insertByTitle=Ctrl+Insert
        # Show code suggestions: Dashboard-only shortcut inside the Routine editor to open Java and escorIA autocomplete. (shortcut)
        routineEditor.suggestions=Ctrl+Space
        """;

    private final Path file;
    private final Map<String, String> values = new LinkedHashMap<>(DEFAULTS);
    private final List<Runnable> listeners = new ArrayList<>();

    KeyBindings() {
        this(DEFAULT_FILE);
    }

    KeyBindings(Path file) {
        this.file = file;
        load();
    }

    void ensureTemplate() {
        if (Files.exists(file)) {
            return;
        }
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(file, TEMPLATE, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        } catch (IOException ignored) {
            // Best-effort template initialization.
        }
    }

    static Map<String, String> defaults() {
        return DEFAULTS;
    }

    static String label(String key) {
        return switch (key) {
            case INSERT_BY_TITLE -> "Routine editor: Insert Operation/Routine by title";
            case SUGGESTIONS -> "Routine editor: Code suggestions";
            default -> key;
        };
    }

    Path file() {
        return file;
    }

    String getRaw(String key) {
        return values.getOrDefault(key, DEFAULTS.getOrDefault(key, ""));
    }

    KeyCombination get(String key) {
        String raw = getRaw(key);
        KeyCombination parsed = parse(raw);
        if (parsed != null) {
            return parsed;
        }
        String fallback = DEFAULTS.get(key);
        return fallback == null ? null : parse(fallback);
    }

    static KeyCombination parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        String[] parts = trimmed.split("\\+");
        String keyPart = parts[parts.length - 1].strip();
        if (keyPart.length() > 1 && KeyCode.getKeyCode(keyPart) == null) {
            return null;
        }
        try {
            return KeyCombination.valueOf(trimmed);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    void addListener(Runnable listener) {
        listeners.add(listener);
    }

    void load() {
        values.clear();
        values.putAll(DEFAULTS);
        if (!Files.exists(file)) {
            return;
        }
        try {
            for (var entry : ConfigFileStore.readProperties(file).entrySet()) {
                if (DEFAULTS.containsKey(entry.getKey()) && !entry.getValue().isBlank()) {
                    values.put(entry.getKey(), entry.getValue().strip());
                }
            }
        } catch (IOException ignored) {
            // Keep defaults when the file cannot be read.
        }
    }

    void saveAll(Map<String, String> updated) throws IOException {
        for (var entry : updated.entrySet()) {
            String raw = entry.getValue() == null ? "" : entry.getValue().strip();
            if (parse(raw) == null) {
                throw new IllegalArgumentException(
                    "Invalid shortcut for '" + entry.getKey() + "': " + raw
                );
            }
        }
        var saved = new LinkedHashMap<String, String>();
        if (Files.exists(file)) saved.putAll(ConfigFileStore.readProperties(file));
        for (String key : DEFAULTS.keySet()) saved.putIfAbsent(key, values.get(key));
        saved.putAll(updated);
        ConfigFileStore.writeProperties(file, saved, "escorIA Dashboard settings");
        load();
        for (var listener : listeners) {
            listener.run();
        }
    }

    void resetToDefaults() throws IOException {
        saveAll(DEFAULTS);
    }

    static KeyCombination defaultTitleCombination() {
        return new KeyCodeCombination(KeyCode.INSERT, KeyCombination.CONTROL_DOWN);
    }

    static KeyCombination defaultSuggestionsCombination() {
        return new KeyCodeCombination(KeyCode.SPACE, KeyCombination.CONTROL_DOWN);
    }
}
