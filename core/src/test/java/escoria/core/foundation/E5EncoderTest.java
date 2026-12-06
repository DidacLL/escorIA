package escoria.core.foundation;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.semantic.E5Role;
import escoria.core.FoundationAccess;
import escoria.core.PlanDSettings;
import escoria.core.Settings;
import escoria.core.semantic.E5Encoder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class E5EncoderTest {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @TempDir
    Path tempDir;

    @Test
    void reportsUnavailabilityWhenDisabledOrMissingFiles() throws IOException {
        Settings settings = FoundationAccess.newSettings(tempDir);
        PlanDSettings.register(settings);
        try (E5Encoder disabled = new E5Encoder(settings, tempDir.resolve("native"))) {
            assertTrue(disabled.unavailabilityReason().isPresent());
            assertThrows(IllegalStateException.class, () -> disabled.encode("hello", E5Role.QUERY));
        }

        Path modelDir = tempDir.resolve("model-missing-onnx");
        Files.createDirectories(modelDir);
        Files.writeString(modelDir.resolve("tokenizer.json"), "{}");
        Files.writeString(tempDir.resolve("encoder-e5.json"), JSON.objectNode()
                .put("enabled", true)
                .put("modelDirectory", modelDir.toString())
                .put("threads", 2)
                .toString());

        Settings missingOnnxSettings = FoundationAccess.newSettings(tempDir);
        PlanDSettings.register(missingOnnxSettings);
        try (E5Encoder missingOnnx = new E5Encoder(missingOnnxSettings, tempDir.resolve("native"))) {
            assertTrue(missingOnnx.unavailabilityReason().isPresent());
        }
    }

    @Test
    void resolvesStandardModelQuantizedOnnxAndNestedOnnxLayout() throws IOException {
        for (String relative : List.of("model_quantized.onnx", "onnx/model_quantized.onnx", "e5.onnx")) {
            Path dir = Files.createTempDirectory(tempDir, "layout-");
            Path modelDir = dir.resolve("model");
            Files.createDirectories(modelDir);
            Files.writeString(modelDir.resolve("tokenizer.json"), "{}");
            Path onnxFile = modelDir.resolve(relative);
            Files.createDirectories(onnxFile.getParent());
            Files.writeString(onnxFile, "placeholder");
            Files.writeString(dir.resolve("encoder-e5.json"), JSON.objectNode()
                    .put("enabled", true)
                    .put("modelDirectory", modelDir.toString())
                    .put("threads", 2)
                    .toString());

            Settings settings = FoundationAccess.newSettings(dir);
            PlanDSettings.register(settings);
            try (E5Encoder encoder = new E5Encoder(settings, dir.resolve("native"))) {
                assertTrue(encoder.unavailabilityReason().isEmpty(), "Expected available config for " + relative);
            }
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void stagesAllFourWindowsCpuDllsIntoIsolatedDirectoryAndPointsToFile() {
        String prevRust = System.getProperty("RUST_LIBRARY_PATH");
        String prevOffline = System.getProperty("ai.djl.offline");
        try {
            System.clearProperty("RUST_LIBRARY_PATH");
            System.clearProperty("ai.djl.offline");

            Path stagingDir = tempDir.resolve("native-tokenizer");
            Path resolved = E5Encoder.prepareWindowsNativeTokenizer(stagingDir);

            assertEquals("true", System.getProperty("ai.djl.offline"));
            Path expectedDll = stagingDir.resolve("tokenizers.dll").toAbsolutePath().normalize();
            assertEquals(expectedDll, resolved);
            assertEquals(expectedDll.toString(), System.getProperty("RUST_LIBRARY_PATH"));
            assertTrue(Files.isRegularFile(expectedDll));
            for (String dll : List.of(
                    "libwinpthread-1.dll", "libgcc_s_seh-1.dll", "libstdc++-6.dll", "tokenizers.dll")) {
                assertTrue(Files.isRegularFile(stagingDir.resolve(dll)), "Missing staged DLL: " + dll);
            }
        } finally {
            restoreProperty("RUST_LIBRARY_PATH", prevRust);
            restoreProperty("ai.djl.offline", prevOffline);
        }
    }

    @Test
    @EnabledIf("hasLocalE5Assets")
    void encodesRealMultilingualE5ModelWhenAssetsExist() throws IOException {
        Path assets = localE5AssetsDir();
        Files.writeString(tempDir.resolve("encoder-e5.json"), JSON.objectNode()
                .put("enabled", true)
                .put("modelDirectory", assets.toString())
                .put("threads", 2)
                .toString());

        Settings settings = FoundationAccess.newSettings(tempDir);
        PlanDSettings.register(settings);

        E5Encoder encoder = new E5Encoder(settings);
        assertTrue(encoder.unavailabilityReason().isEmpty());

        try (encoder) {
            assertThrows(IllegalArgumentException.class, () -> encoder.encode("   ", E5Role.QUERY));
            assertThrows(IllegalArgumentException.class,
                    () -> encoder.encode("house ".repeat(650), E5Role.PASSAGE));

            float[] query = encoder.encode("Quan arriba el tren?", E5Role.QUERY);
            float[] railPassage = encoder.encode("El tren arriba a les nou.", E5Role.PASSAGE);
            float[] recipePassage = encoder.encode("La recepta porta ous i farina.", E5Role.PASSAGE);

            assertUnitVector(query);
            assertUnitVector(railPassage);
            assertUnitVector(recipePassage);

            double railSim = dot(query, railPassage);
            double recipeSim = dot(query, recipePassage);
            assertTrue(railSim > recipeSim,
                    "Expected railway similarity (" + railSim + ") > recipe similarity (" + recipeSim + ")");
        }

        assertThrows(IllegalStateException.class, () -> encoder.encode("after close", E5Role.QUERY));
    }

    static boolean hasLocalE5Assets() {
        Path assets = localE5AssetsDir();
        return assets != null
                && Files.isRegularFile(assets.resolve("e5.onnx"))
                && Files.isRegularFile(assets.resolve("tokenizer.json"));
    }

    private static Path localE5AssetsDir() {
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData == null || localAppData.isBlank()) {
            return null;
        }
        return Path.of(localAppData, "Temp", "escoria-38-6892d539ef3b49be9415cb865c293622-assets");
    }

    private static void assertUnitVector(float[] vector) {
        assertEquals(384, vector.length);
        double sq = 0.0;
        for (float v : vector) {
            assertTrue(Float.isFinite(v), "Expected finite component");
            sq += (double) v * v;
        }
        double norm = Math.sqrt(sq);
        assertTrue(Math.abs(norm - 1.0) <= 1e-4, "Expected unit norm within 1e-4, got " + norm);
    }

    private static double dot(float[] a, float[] b) {
        double sum = 0.0;
        for (int i = 0; i < a.length; i++) {
            sum += (double) a[i] * b[i];
        }
        return sum;
    }

    private static void restoreProperty(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }
}
