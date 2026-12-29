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

        var ampere = new SystemResources.Gpu("gpu", "Ampere", null, null,
            SystemResources.Gpu.Vendor.NVIDIA, "8.6", "572.0");
        var modernNvidia = new SystemResources(reduced.installed(), reduced.available(), List.of(ampere));
        assertEquals("b13368-win-cuda12-x64", LlamaCppSetup.recommendedRuntime(catalog.runtimes(), modernNvidia).id());

        // An NVIDIA GPU with an older/unreported driver falls back to Vulkan rather than CPU.
        var olderDriver = new SystemResources.Gpu("gpu", "Legacy", null, null,
            SystemResources.Gpu.Vendor.NVIDIA, "8.6", "535.0");
        var vulkanFallback = new SystemResources(reduced.installed(), reduced.available(), List.of(olderDriver));
        assertEquals("Vulkan", LlamaCppSetup.recommendedRuntime(catalog.runtimes(), vulkanFallback).backend());

        // Pending GPU observation falls back safely to CPU rather than returning null.
        var pending = new SystemResources(reduced.installed(), reduced.available(), List.of(), false);
        assertEquals("CPU", LlamaCppSetup.recommendedRuntime(catalog.runtimes(), pending).backend());

        Path file = root.resolve("configuration/llama-recommendations.json");
        Files.writeString(file, "{\"runtimes\":[],\"models\":[]}");
        assertTrue(setup.catalog().models().isEmpty());
    }

    @Test
    void existingRuntimeMustPassCompatibilityCheckBeforeActivation() throws IOException {
        var setup = new LlamaCppSetup(root);
        Path fakeBinary = Files.writeString(root.resolve("not-llama.bat"), "@echo not a llama binary\r\n");
        assertThrows(IOException.class, () -> setup.useBinary(fakeBinary));
        assertTrue(setup.configuredBinary().isEmpty());
    }

    @Test
    void onnxCudaSetupRecognizesOwnerProvidedRuntimeWithoutManagedDependencyBundle() throws IOException {
        Path customRuntime = Files.createDirectories(root.resolve("owner-ort"));
        Files.write(customRuntime.resolve(System.mapLibraryName("onnxruntime")), new byte[]{1});
        Files.write(customRuntime.resolve(System.mapLibraryName("onnxruntime4j_jni")), new byte[]{1});
        assertTrue(OnnxCudaSetup.hasCoreRuntimeFiles(customRuntime));

        Path config = root.resolve("configuration/escoria.properties");
        Files.createDirectories(config.getParent());
        Files.writeString(config, "onnx.provider=CUDA\nonnx.native.directory=" + customRuntime.toString().replace("\\", "\\\\") + "\n");
        var cudaSetup = new OnnxCudaSetup(root);
        assertEquals(customRuntime.toAbsolutePath().normalize(), cudaSetup.configuredDirectory().orElseThrow());
        assertEquals(customRuntime.toAbsolutePath().normalize(), cudaSetup.detectDirectory().orElseThrow());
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
