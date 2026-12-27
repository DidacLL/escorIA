package escoria.dashboard;

import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyBindingsTest {

    @TempDir
    Path tempDir;

    @Test
    void savesReloadsAndNotifiesListeners() throws Exception {
        Path file = tempDir.resolve("dashboard.properties");
        var bindings = new KeyBindings(file);
        var notified = new AtomicInteger();
        bindings.addListener(notified::incrementAndGet);

        bindings.saveAll(Map.of(
            KeyBindings.INSERT_BY_TITLE, "Alt+O",
            KeyBindings.SUGGESTIONS, "Ctrl+Shift+Space"
        ));

        assertTrue(Files.exists(file));
        assertEquals(1, notified.get());

        var reloaded = new KeyBindings(file);
        assertEquals(new KeyCodeCombination(KeyCode.O, KeyCombination.ALT_DOWN),
            reloaded.get(KeyBindings.INSERT_BY_TITLE));
        assertEquals(new KeyCodeCombination(KeyCode.SPACE, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN),
            reloaded.get(KeyBindings.SUGGESTIONS));

        reloaded.resetToDefaults();
        assertEquals(KeyBindings.DEFAULT_INSERT_BY_TITLE, reloaded.getRaw(KeyBindings.INSERT_BY_TITLE));
        assertEquals(KeyBindings.DEFAULT_SUGGESTIONS, reloaded.getRaw(KeyBindings.SUGGESTIONS));
    }

    @Test
    void rejectsInvalidShortcutAndFallsBackWhenFileCorrupted() throws Exception {
        Path file = tempDir.resolve("bad.properties");
        var bindings = new KeyBindings(file);
        assertThrows(IllegalArgumentException.class, () ->
            bindings.saveAll(Map.of(KeyBindings.INSERT_BY_TITLE, "NotAKey+Combo+ZZZ")));

        Files.writeString(file, "routineEditor.insertByTitle=GarbageShortcut\n");
        var loaded = new KeyBindings(file);
        assertEquals(KeyBindings.defaultTitleCombination(), loaded.get(KeyBindings.INSERT_BY_TITLE));
    }
    @Test
    void preservesOtherSettingsAddedAfterTheEditorOpened() throws Exception {
        Path file = tempDir.resolve("dashboard.properties");
        var bindings = new KeyBindings(file);
        Files.writeString(file, "# owner shortcut\nhome.custom=  owner value  \n");
        bindings.saveAll(Map.of(KeyBindings.SUGGESTIONS, "Alt+O"));
        assertTrue(Files.readString(file).contains("home.custom=  owner value  "));
        assertEquals("Alt+O", ConfigFileStore.readProperties(file).get(KeyBindings.SUGGESTIONS));
    }
}
