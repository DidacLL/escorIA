package escoria.dashboard;

import escoria.protocol.SystemResources;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class LlamaCppSetupTest {
    @TempDir Path root;

    @Test
    void resourcesAreRecommendedFromSnapshotAndCatalogIsOwnerEditable() throws IOException {
        var setup = new LlamaCppSetup(root);
        var catalog = setup.catalog();
        assertFalse(catalog.runtimes().isEmpty());
        assertFalse(catalog.models().isEmpty());
        assertEquals("CPU", LlamaCppSetup.recommendedRuntime(catalog.runtimes(), null).backend());
        var reduced = new SystemResources(new SystemResources.Installed(8, 8L * 1024 * 1024 * 1024),
            new SystemResources.Available(null, 3L * 1024 * 1024 * 1024, new SystemResources.Disk(root.toString(), 20_000_000_000L)), List.of());
        assertTrue(LlamaCppSetup.recommendedModel(catalog.models(), reduced).title().contains("0.6B"));
        var pascal = new SystemResources.Gpu("gpu", "Pascal", null, null,
            SystemResources.Gpu.Vendor.NVIDIA, "6.1", "581.57");
        var accelerated = new SystemResources(reduced.installed(), reduced.available(), List.of(pascal));
        assertEquals("b10964-win-cuda12-x64", LlamaCppSetup.recommendedRuntime(catalog.runtimes(), accelerated).id());
        Path file = root.resolve("configuration/llama-recommendations.json");
        Files.writeString(file, "{\"runtimes\":[],\"models\":[]}");
        assertTrue(setup.catalog().models().isEmpty());
    }

    @Test
    void localModelMustBeGgufAndOwnerSettingsArePreserved() throws IOException {
        Path config = root.resolve("configuration/escoria.properties");
        Files.createDirectories(config.getParent());
        Files.writeString(config, "# owner note\nembedding.onnx.model=my-local-model.onnx\n");
        var setup = new LlamaCppSetup(root);
        Path invalid = Files.writeString(root.resolve("bad.gguf"), "not a model");
        assertThrows(IOException.class, () -> setup.useModel(invalid));
        assertTrue(setup.configuredModel().isEmpty());
        Path model = Files.write(root.resolve("owner.gguf"), new byte[] {'G','G','U','F',1,0,0,0});
        assertEquals(model, setup.useModel(model));
        assertEquals(model, setup.configuredModel().orElseThrow());
        assertTrue(Files.readString(config).contains("# owner note"));
        assertEquals("my-local-model.onnx", ConfigFileStore.readProperties(config).get("embedding.onnx.model"));
    }
}
