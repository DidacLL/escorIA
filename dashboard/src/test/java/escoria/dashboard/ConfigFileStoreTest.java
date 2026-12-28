package escoria.dashboard;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigFileStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void discoversFilesAndClassifiesKinds() throws Exception {
        Path nested = tempDir.resolve("tiers");
        Files.createDirectories(nested);
        Path props = tempDir.resolve("a.properties");
        Path json = nested.resolve("b.json");
        Path txt = tempDir.resolve("notes.md");
        Path bin = tempDir.resolve("model.gguf");
        Files.writeString(props, "k=v\n");
        Files.writeString(json, "{}");
        Files.writeString(txt, "# Hello");
        Files.write(bin, new byte[]{1, 2, 3});

        var found = ConfigFileStore.discover(tempDir);
        assertEquals(4, found.size());
        assertEquals(ConfigFileStore.Kind.PROPERTIES, ConfigFileStore.kindOf(props));
        assertEquals(ConfigFileStore.Kind.JSON, ConfigFileStore.kindOf(json));
        assertEquals(ConfigFileStore.Kind.TEXT, ConfigFileStore.kindOf(txt));
        assertEquals(ConfigFileStore.Kind.BINARY, ConfigFileStore.kindOf(bin));
    }

    @Test
    void roundTripsPropertiesAndValidatesJsonWithoutCorruptingDisk() throws Exception {
        Path props = tempDir.resolve("rec.properties");
        ConfigFileStore.writeProperties(props, Map.of("gpu.4gb", "small-model", "cpu", "tiny-model"), "test");
        var read = ConfigFileStore.readProperties(props);
        assertEquals("small-model", read.get("gpu.4gb"));
        assertEquals("tiny-model", read.get("cpu"));

        Path json = tempDir.resolve("cfg.json");
        ConfigFileStore.writeJson(json, "{\"enabled\":true,\"topK\":5}");
        String saved = ConfigFileStore.readText(json);
        assertTrue(saved.contains("\"enabled\" : true") || saved.contains("\"enabled\": true"));

        assertThrows(Exception.class, () -> ConfigFileStore.writeJson(json, "{ broken json"));
        // Original valid file must remain intact.
        assertEquals(saved, ConfigFileStore.readText(json));
    }

    @Test
    void propertiesEditorReadsAndWritesTheSameUtf8AsCore() throws Exception {
        Path configuration = tempDir.resolve("escoria.properties");
        String model = "recursos/embeddings-ç漢.onnx";
        Files.writeString(configuration, "embedding.onnx.model=" + model + "\n");
        var edited = new java.util.LinkedHashMap<>(ConfigFileStore.readProperties(configuration));
        assertEquals(model, edited.get("embedding.onnx.model"));
        edited.put("desktop.text.size", "31");
        ConfigFileStore.writeProperties(configuration, edited, "Configuració");

        var properties = new java.util.Properties();
        try (var reader = Files.newBufferedReader(configuration)) {
            properties.load(reader);
        }
        assertEquals(model, properties.getProperty("embedding.onnx.model"));
        assertEquals("31", properties.getProperty("desktop.text.size"));
    }

    @Test
    void readsLeadingCommentsAndDescribesKnownFiles() throws Exception {
        Path props = tempDir.resolve("custom.properties");
        Files.writeString(props, "# Recommended models by VRAM\n# Mon Dec 22 02:00:00 CET 2026\ncpu=tiny\n");
        assertTrue(ConfigFileStore.readLeadingComments(props).contains("Recommended models by VRAM"));
        assertTrue(ConfigFileStore.describe(tempDir.resolve("escoria.properties"), ConfigFileStore.Kind.PROPERTIES).contains("Key/value settings"));
        assertTrue(ConfigFileStore.describe(props, ConfigFileStore.Kind.PROPERTIES).contains("Recommended models"));
        assertTrue(ConfigFileStore.describe(tempDir.resolve("settings.json"), ConfigFileStore.Kind.JSON).contains("JSON"));
    }
    @Test
    void preservesOwnerCommentsAndUnchangedPropertyText() throws Exception {
        Path file = tempDir.resolve("settings.properties");
        Files.writeString(file, "# owner note\nother : unchanged\n# model configuration\nmodel = old\n");
        var updated = new java.util.LinkedHashMap<>(ConfigFileStore.readProperties(file));
        updated.put("model", "new");
        ConfigFileStore.writeProperties(file, updated, "Dashboard");
        String saved = Files.readString(file);
        assertTrue(saved.contains("# owner note\nother : unchanged\n# model configuration\n"));
        assertEquals("new", ConfigFileStore.readProperties(file).get("model"));
    }

    @Test
    void readsAndUncommentsTemplatePropertyEntriesWhilePreservingNotes() throws Exception {
        Path file = tempDir.resolve("escoria.properties");
        Files.writeString(file, """
            # --- Desktop Text Overlay ---
            # Overlay color: Foreground color (#RRGGBB)
            # desktop.text.color=#FFFFFF
            # Overlay size: Font size (8..96)
            # desktop.text.size=24

            # --- ONNX Runtime ---
            # Accelerator: Backend [CPU | CUDA | DIRECT_ML]
            onnx.provider=CPU
            onnx.threads=4
            """);

        var entries = ConfigFileStore.readPropertyEntries(file);
        assertEquals(4, entries.size());
        assertEquals("desktop.text.color", entries.get(0).key());
        assertEquals("Desktop Text Overlay", entries.get(0).section());
        assertEquals("Overlay color", entries.get(0).title());
        assertEquals("Foreground color", entries.get(0).description());
        assertEquals("#rrggbb", entries.get(0).hint());
        assertEquals("#FFFFFF", entries.get(0).defaultValue());
        assertEquals(false, entries.get(0).active());
        assertEquals(8.0, entries.get(1).min());
        assertEquals(96.0, entries.get(1).max());
        assertEquals(java.util.List.of("CPU", "CUDA", "DIRECT_ML"), entries.get(2).choices());
        assertEquals("Desktop · Text", ConfigFileStore.groupOf("desktop.text.color"));
        assertEquals("Onnx", ConfigFileStore.groupOf("onnx.provider"));
        assertEquals("Provider", ConfigFileStore.labelOf("onnx.provider"));

        // Activate desktop.text.color and keep desktop.text.size commented.
        var edited = new java.util.ArrayList<ConfigFileStore.PropertyEntry>();
        for (var e : entries) {
            if (e.key().equals("desktop.text.color")) {
                edited.add(e.withValue("#00FFAA", true));
            } else {
                edited.add(e);
            }
        }
        ConfigFileStore.writePropertyEntries(file, edited, "Dashboard");

        String saved = Files.readString(file);
        assertTrue(saved.contains("# --- Desktop Text Overlay ---"));
        assertTrue(saved.contains("# desktop.text.size=24"));
        var active = ConfigFileStore.readProperties(file);
        assertEquals("#00FFAA", active.get("desktop.text.color"));
        assertEquals("CPU", active.get("onnx.provider"));
        assertEquals(null, active.get("desktop.text.size"));
    }
    @Test
    void appliesOnlyEditedPropertiesEvenWhenOwnerChangesAnotherProperty() throws Exception {
        Path file = tempDir.resolve("settings.properties");
        Files.writeString(file, "# owner preference\nowner.note : unchanged\nmodel = original\nscore=0.123456\n");
        var model = ConfigFileStore.readPropertyEntries(file).stream()
            .filter(entry -> entry.key().equals("model")).findFirst().orElseThrow();
        Files.writeString(file, "# owner preference\nowner.note : externally edited\nmodel = original\nscore=0.123456\nnew.setting=yes\n");

        ConfigFileStore.writePropertyEntries(file, java.util.List.of(model.withValue("new", true)), "Dashboard");

        assertEquals(Map.of("owner.note", "externally edited", "model", "new", "score", "0.123456",
            "new.setting", "yes"), ConfigFileStore.readProperties(file));
        assertTrue(Files.readString(file).contains("owner.note : externally edited"));
    }

    @Test
    void explicitRemovalDeletesDuplicateActiveDefinitions() throws Exception {
        Path file = tempDir.resolve("settings.properties");
        Files.writeString(file, "custom.setting=first\nuntouched=keep\ncustom.setting=effective\n");
        var setting = ConfigFileStore.readPropertyEntries(file).stream()
            .filter(entry -> entry.key().equals("custom.setting")).findFirst().orElseThrow();
        ConfigFileStore.writePropertyEntries(file, java.util.List.of(setting.withValue("", false)), "Dashboard");
        assertEquals(Map.of("untouched", "keep"), ConfigFileStore.readProperties(file));
    }

}
