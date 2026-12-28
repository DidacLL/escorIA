package escoria.dashboard;

import escoria.protocol.ApplicationPaths;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Local owner organization for the Dashboard: custom display names for Operations/Routines,
 * Home shortcut buttons, and named expandable favorite lists.
 *
 * <p>Stored in {@code configuration/dashboard-organization.properties} independently of Core
 * Trigger bindings and without altering Java class identities.
 */
final class DashboardOrganization {

    private static final Logger LOG = Logger.getLogger(DashboardOrganization.class.getName());
    static final Path DEFAULT_FILE = ApplicationPaths.CONFIGURATION.resolve("dashboard-organization.properties");
    private static final String KEY_SHORTCUTS = "home.shortcuts";
    private static final String PREFIX_RENAME = "rename.";
    private static final String PREFIX_LIST = "list.";

    private final Path file;
    private final LinkedHashSet<String> shortcuts = new LinkedHashSet<>();
    private final Map<String, String> renames = new LinkedHashMap<>();
    private final Map<String, LinkedHashSet<String>> lists = new LinkedHashMap<>();
    private final List<Runnable> listeners = new ArrayList<>();

    DashboardOrganization() {
        this(DEFAULT_FILE);
    }

    DashboardOrganization(Path file) {
        this.file = file;
        load();
    }

    void addListener(Runnable listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    // --- Owner display names (#131) ---

    String customName(String className) {
        return className == null ? null : renames.get(className);
    }

    /** Resolves owner rename -> Operation title -> simple class name while preserving class identity. */
    String displayName(String className, String discoveredTitle) {
        String custom = customName(className);
        if (custom != null && !custom.isBlank()) {
            return custom;
        }
        if (discoveredTitle != null && !discoveredTitle.isBlank()) {
            return discoveredTitle;
        }
        return ClassNames.display(className);
    }

    void setCustomName(String className, String newTitle) {
        if (className == null || className.isBlank()) {
            return;
        }
        String trimmed = newTitle == null ? "" : newTitle.strip();
        if (trimmed.isEmpty()) {
            if (renames.remove(className) != null) {
                save();
                notifyListeners();
            }
        } else if (!trimmed.equals(renames.put(className, trimmed))) {
            save();
            notifyListeners();
        }
    }

    // --- Home shortcuts (#130) ---

    boolean isShortcut(String className) {
        return className != null && shortcuts.contains(className);
    }

    List<String> shortcuts() {
        return List.copyOf(shortcuts);
    }

    boolean toggleShortcut(String className) {
        if (className == null || className.isBlank()) {
            return false;
        }
        boolean added = shortcuts.contains(className)
            ? !shortcuts.remove(className)
            : shortcuts.add(className);
        save();
        notifyListeners();
        return added;
    }

    void removeShortcut(String className) {
        if (className != null && shortcuts.remove(className)) {
            save();
            notifyListeners();
        }
    }

    // --- Named expandable favorite lists (#130) ---

    Map<String, List<String>> favoriteLists() {
        var copy = new LinkedHashMap<String, List<String>>();
        for (var entry : lists.entrySet()) {
            copy.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        return copy;
    }

    List<String> listNames() {
        return List.copyOf(lists.keySet());
    }

    void addToList(String listName, String className) {
        if (listName == null || listName.isBlank() || className == null || className.isBlank()) {
            return;
        }
        String cleanList = listName.strip();
        if (lists.computeIfAbsent(cleanList, k -> new LinkedHashSet<>()).add(className)) {
            save();
            notifyListeners();
        }
    }

    void removeFromList(String listName, String className) {
        if (listName == null || className == null) {
            return;
        }
        var items = lists.get(listName);
        if (items != null && items.remove(className)) {
            if (items.isEmpty()) {
                lists.remove(listName);
            }
            save();
            notifyListeners();
        }
    }

    private void load() {
        shortcuts.clear();
        renames.clear();
        lists.clear();
        if (!Files.isRegularFile(file)) {
            return;
        }
        var props = new Properties();
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            props.load(reader);
            for (String item : parseCsv(props.getProperty(KEY_SHORTCUTS))) {
                shortcuts.add(item);
            }
            for (String key : props.stringPropertyNames()) {
                if (key.startsWith(PREFIX_RENAME)) {
                    String cls = key.substring(PREFIX_RENAME.length()).strip();
                    String val = props.getProperty(key, "").strip();
                    if (!cls.isEmpty() && !val.isEmpty()) {
                        renames.put(cls, val);
                    }
                } else if (key.startsWith(PREFIX_LIST)) {
                    String listName = key.substring(PREFIX_LIST.length()).strip();
                    var items = parseCsv(props.getProperty(key));
                    if (!listName.isEmpty() && !items.isEmpty()) {
                        lists.put(listName, new LinkedHashSet<>(items));
                    }
                }
            }
        } catch (IOException | IllegalArgumentException failure) {
            LOG.log(Level.WARNING, "Could not load Dashboard organization from " + file, failure);
        }
    }

    private void save() {
        var props = new Properties();
        if (!shortcuts.isEmpty()) {
            props.setProperty(KEY_SHORTCUTS, String.join(",", shortcuts));
        }
        for (var entry : renames.entrySet()) {
            props.setProperty(PREFIX_RENAME + entry.getKey(), entry.getValue());
        }
        for (var entry : lists.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                props.setProperty(PREFIX_LIST + entry.getKey(), String.join(",", entry.getValue()));
            }
        }
        Path tmp = null;
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            tmp = Files.createTempFile(parent, "dashboard-org-", ".tmp");
            try (var writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                props.store(writer, "escorIA Dashboard owner organization (renames, shortcuts, lists)");
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            tmp = null;
        } catch (IOException failure) {
            LOG.log(Level.WARNING, "Could not save Dashboard organization to " + file, failure);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // Best-effort temp cleanup.
                }
            }
        }
    }

    private static List<String> parseCsv(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(raw.split(","))
            .map(String::strip)
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toList());
    }

    private void notifyListeners() {
        for (var listener : List.copyOf(listeners)) {
            listener.run();
        }
    }
}
