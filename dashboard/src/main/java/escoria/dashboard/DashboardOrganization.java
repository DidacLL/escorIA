package escoria.dashboard;

import escoria.protocol.ApplicationPaths;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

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

    private record State(LinkedHashSet<String> shortcuts, Map<String, String> renames,
                         Map<String, LinkedHashSet<String>> lists) {
        State() {
            this(new LinkedHashSet<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        }
    }

    private final Path file;
    private State state = new State();
    private String loadNotice = "";
    private final List<Runnable> listeners = new ArrayList<>();

    DashboardOrganization() {
        this(DEFAULT_FILE);
    }

    DashboardOrganization(Path file) {
        this.file = file;
        try {
            state = load();
        } catch (IOException failure) {
            loadNotice = "Could not read Dashboard organization: " + failure.getMessage();
            LOG.log(Level.WARNING, "Could not load Dashboard organization from " + file, failure);
        }
    }

    void addListener(Runnable listener) {
        if (listener != null) listeners.add(listener);
    }

    Path file() {
        return file;
    }

    void reload() {
        try {
            State next = load();
            boolean changed = !properties(state).equals(properties(next)) || !loadNotice.isEmpty();
            state = next;
            loadNotice = "";
            if (changed) {
                for (var listener : List.copyOf(listeners)) listener.run();
            }
        } catch (IOException failure) {
            loadNotice = "Could not read Dashboard organization: " + failure.getMessage();
            LOG.log(Level.WARNING, "Could not reload Dashboard organization from " + file, failure);
        }
    }

    String loadNotice() {
        return loadNotice;
    }

    String customName(String className) {
        return className == null ? null : state.renames().get(className);
    }

    /** Resolves owner rename -> Operation title -> simple class name while preserving class identity. */
    String displayName(String className, String discoveredTitle) {
        String custom = customName(className);
        if (custom != null && !custom.isBlank()) return custom;
        if (discoveredTitle != null && !discoveredTitle.isBlank()) return discoveredTitle;
        return ClassNames.display(className);
    }

    void setCustomName(String className, String newTitle) {
        if (className == null || className.isBlank()) return;
        String trimmed = newTitle == null ? "" : newTitle.strip();
        update(next -> {
            if (trimmed.isEmpty()) next.renames().remove(className);
            else next.renames().put(className, trimmed);
        });
    }

    boolean isShortcut(String className) {
        return className != null && state.shortcuts().contains(className);
    }

    List<String> shortcuts() {
        return List.copyOf(state.shortcuts());
    }

    boolean toggleShortcut(String className) {
        if (className == null || className.isBlank()) return false;
        boolean add = !isShortcut(className);
        update(next -> {
            if (add) next.shortcuts().add(className);
            else next.shortcuts().remove(className);
        });
        return isShortcut(className);
    }

    void removeShortcut(String className) {
        if (className != null) update(next -> next.shortcuts().remove(className));
    }

    Map<String, List<String>> favoriteLists() {
        var copy = new LinkedHashMap<String, List<String>>();
        for (var entry : state.lists().entrySet()) {
            copy.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        return copy;
    }

    List<String> listNames() {
        return List.copyOf(state.lists().keySet());
    }

    void addToList(String listName, String className) {
        if (listName == null || listName.isBlank() || className == null || className.isBlank()) return;
        String cleanList = listName.strip();
        update(next -> next.lists().computeIfAbsent(cleanList, k -> new LinkedHashSet<>()).add(className));
    }

    void removeFromList(String listName, String className) {
        if (listName == null || className == null) return;
        update(next -> {
            var items = next.lists().get(listName);
            if (items != null && items.remove(className) && items.isEmpty()) next.lists().remove(listName);
        });
    }

    private State load() throws IOException {
        State loaded = new State();
        if (!Files.exists(file)) return loaded;
        var props = ConfigFileStore.readProperties(file);
        loaded.shortcuts().addAll(parseCsv(props.get(KEY_SHORTCUTS)));
        for (String key : props.keySet()) {
            if (key.startsWith(PREFIX_RENAME)) {
                String cls = key.substring(PREFIX_RENAME.length()).strip();
                String val = props.get(key).strip();
                if (!cls.isEmpty() && !val.isEmpty()) loaded.renames().put(cls, val);
            } else if (key.startsWith(PREFIX_LIST)) {
                String listName = key.substring(PREFIX_LIST.length()).strip();
                var items = parseCsv(props.get(key));
                if (!listName.isEmpty() && !items.isEmpty()) {
                    loaded.lists().put(listName, new LinkedHashSet<>(items));
                }
            }
        }
        return loaded;
    }

    private static Map<String, String> properties(State source) {
        var props = new LinkedHashMap<String, String>();
        if (!source.shortcuts().isEmpty()) props.put(KEY_SHORTCUTS, String.join(",", source.shortcuts()));
        for (var entry : source.renames().entrySet()) {
            props.put(PREFIX_RENAME + entry.getKey(), entry.getValue());
        }
        for (var entry : source.lists().entrySet()) {
            if (!entry.getValue().isEmpty()) {
                props.put(PREFIX_LIST + entry.getKey(), String.join(",", entry.getValue()));
            }
        }
        return props;
    }

    /**
     * Apply the requested change to the current file, then publish the persisted state. A failed
     * read or write leaves the displayed state unchanged, and unrelated owner properties survive.
     */
    private void update(Consumer<State> change) {
        State next;
        try {
            synchronized (ConfigFileStore.class) {
                next = load();
                var before = properties(next);
                change.accept(next);
                var after = properties(next);
                var keys = new LinkedHashSet<>(before.keySet());
                keys.addAll(after.keySet());
                var patch = new ArrayList<ConfigFileStore.PropertyEntry>();
                for (String key : keys) {
                    String value = after.get(key);
                    if (!Objects.equals(before.get(key), value)) {
                        patch.add(new ConfigFileStore.PropertyEntry(key, value == null ? "" : value,
                            "", "", value != null));
                    }
                }
                if (!patch.isEmpty()) {
                    ConfigFileStore.writePropertyEntries(file, patch, "escorIA Dashboard owner organization");
                }
            }
        } catch (IOException failure) {
            LOG.log(Level.WARNING, "Could not save Dashboard organization to " + file, failure);
            throw new UncheckedIOException("Could not save Dashboard organization: " + failure.getMessage(), failure);
        }
        boolean changed = !properties(state).equals(properties(next)) || !loadNotice.isEmpty();
        state = next;
        loadNotice = "";
        if (changed) {
            for (var listener : List.copyOf(listeners)) listener.run();
        }
    }

    private static List<String> parseCsv(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return java.util.Arrays.stream(raw.split(","))
            .map(String::strip)
            .filter(s -> !s.isEmpty())
            .toList();
    }
}
