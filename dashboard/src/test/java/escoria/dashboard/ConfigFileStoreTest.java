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
        assertEquals("Recommended models by VRAM", ConfigFileStore.readLeadingComments(props));
        assertTrue(ConfigFileStore.describe(tempDir.resolve("escoria.properties"), ConfigFileStore.Kind.PROPERTIES).contains("Core settings"));
        assertTrue(ConfigFileStore.describe(tempDir.resolve("dashboard.properties"), ConfigFileStore.Kind.PROPERTIES).contains("Dashboard settings"));
        String companion = ConfigFileStore.describe(tempDir.resolve("companion.properties"), ConfigFileStore.Kind.PROPERTIES);
        assertTrue(companion.contains("Companion settings"));
        assertTrue(companion.contains("trigger bindings are configured through Core"));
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
}
