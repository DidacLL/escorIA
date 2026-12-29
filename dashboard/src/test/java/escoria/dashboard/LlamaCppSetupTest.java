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

        // Without backend-specific evidence (e.g., an incompatible/older CUDA driver), recommend CPU rather than falling back to Vulkan.
        var olderDriver = new SystemResources.Gpu("gpu", "Legacy", null, null,
            SystemResources.Gpu.Vendor.NVIDIA, "8.6", "535.0");
        var cpuFallback = new SystemResources(reduced.installed(), reduced.available(), List.of(olderDriver));
        assertEquals("CPU", LlamaCppSetup.recommendedRuntime(catalog.runtimes(), cpuFallback).backend());

        // Pending GPU observation falls back safely to CPU rather than returning null.
        var pending = new SystemResources(reduced.installed(), reduced.available(), List.of(), false);
        assertEquals("CPU", LlamaCppSetup.recommendedRuntime(catalog.runtimes(), pending).backend());

        Path file = root.resolve("configuration/llama-recommendations.json");
        Files.writeString(file, "{\"runtimes\":[],\"models\":[]}");
        assertTrue(setup.catalog().models().isEmpty());
    }

    @Test
    void runtimeFilteringHonorsOwnerCatalogOsAndArchitectureAcrossPlatforms() {
        var archive = new LlamaCppSetup.Archive("llama.zip", "https://example.invalid/llama.zip", 1024, "0".repeat(64));
        var catalog = new LlamaCppSetup.Catalog(List.of(
            new LlamaCppSetup.RuntimeOption("win-cpu", "Win CPU", null, "x64", "CPU", null, List.of(archive)),
            new LlamaCppSetup.RuntimeOption("linux-cpu", "Linux CPU", "linux", "x64", "CPU", null, List.of(archive)),
            new LlamaCppSetup.RuntimeOption("mac-metal", "macOS Metal", "macos", "arm64", "Metal", null, List.of(archive))
        ), List.of());

        assertEquals(List.of("win-cpu"), LlamaCppSetup.runtimes(catalog, "Windows 11", "amd64").stream().map(LlamaCppSetup.RuntimeOption::id).toList());
        assertEquals(List.of("linux-cpu"), LlamaCppSetup.runtimes(catalog, "Linux", "x86_64").stream().map(LlamaCppSetup.RuntimeOption::id).toList());
        assertEquals(List.of("mac-metal"), LlamaCppSetup.runtimes(catalog, "Mac OS X", "aarch64").stream().map(LlamaCppSetup.RuntimeOption::id).toList());
        assertTrue(LlamaCppSetup.runtimes(catalog, "Linux", "aarch64").isEmpty());
    }

    @Test
    void existingRuntimeRejectsMissingOrEmptyFilesAndAcceptsExplicitExecutable() throws IOException {
        var setup = new LlamaCppSetup(root);
        assertThrows(IOException.class, () -> setup.useBinary(root.resolve("missing.exe")));
        Path empty = Files.write(root.resolve("empty.exe"), new byte[0]);
        assertThrows(IOException.class, () -> setup.useBinary(empty));
        assertTrue(setup.configuredBinary().isEmpty());

        Path explicitBinary = Files.writeString(root.resolve("custom-llama-cli.bat"), "@echo custom build\r\n");
        explicitBinary.toFile().setExecutable(true);
        assertEquals(explicitBinary.toAbsolutePath().normalize(), setup.useBinary(explicitBinary));
        assertEquals(explicitBinary.toAbsolutePath().normalize(), setup.configuredBinary().orElseThrow());
    }

    @Test
    void cudaManagedInstallIsNotGatedOnGpuProbeObservation() {
        var cudaSetup = new WindowsOnnxCudaSetup(root);
        var noGpus = new SystemResources(
            new SystemResources.Installed(8, 16L * 1024 * 1024 * 1024),
            new SystemResources.Available(null, 8L * 1024 * 1024 * 1024, null),
            List.of(),
            false
        );
        assertEquals(WindowsOnnxCudaSetup.isSupportedPlatform(), cudaSetup.canInstallManaged(noGpus));
        assertFalse(cudaSetup.isRecommended(noGpus));
    }

    @Test
    void externalConfiguredLlamaBinaryIsNotTreatedAsManagedRuntimeCandidate() throws IOException {
        Path externalDir = Files.createDirectories(root.resolve("external-llama"));
        Path externalBinary = Files.writeString(externalDir.resolve("llama.exe"), "cpu-only");
        Path managedBase = root.resolve("tools").resolve("llama.cpp");
        assertFalse(LlamaCppSetup.isCompatibleConfiguredCandidate(externalBinary, managedBase, "cuda-opt"));

        Path otherManaged = Files.createDirectories(managedBase.resolve("cpu-opt")).resolve("llama.exe");
        assertFalse(LlamaCppSetup.isCompatibleConfiguredCandidate(otherManaged, managedBase, "cuda-opt"));

        Path matchingManaged = Files.createDirectories(managedBase.resolve("cuda-opt-alt")).resolve("llama.exe");
        assertTrue(LlamaCppSetup.isCompatibleConfiguredCandidate(matchingManaged, managedBase, "cuda-opt"));
    }

    @Test
    void onnxCudaChecksumManifestDetectsDamagedDlls() throws IOException {
        Path bundle = Files.createDirectories(root.resolve("tools/onnx-cuda/ort-cuda"));
        Files.write(bundle.resolve("onnxruntime.dll"), new byte[]{1, 2, 3, 4});
        assertNull(WindowsOnnxCudaSetup.checkBundleChecksums(bundle, () -> false));

        String validSha = "9f64a747e1b97f131fabb6b447296c9b6f0201e79fb3c5356e6c77e89b6a806a";
        Files.writeString(bundle.resolve("checksums.sha256"), "onnxruntime.dll=" + validSha + "\n");
        assertEquals(Boolean.TRUE, WindowsOnnxCudaSetup.checkBundleChecksums(bundle, () -> false));

        // Corrupting the DLL content while keeping the filename intact must mark it damaged.
        Files.write(bundle.resolve("onnxruntime.dll"), new byte[]{9, 9, 9, 9});
        assertEquals(Boolean.FALSE, WindowsOnnxCudaSetup.checkBundleChecksums(bundle, () -> false));
    }

    @Test
    void onnxAccelerationSetupRecognizesOwnerProvidedRuntimeWithoutManagedDependencyBundle() throws IOException {
        Path customRuntime = Files.createDirectories(root.resolve("owner-ort"));
        Files.write(customRuntime.resolve(System.mapLibraryName("onnxruntime")), new byte[]{1});
        Files.write(customRuntime.resolve(System.mapLibraryName("onnxruntime4j_jni")), new byte[]{1});
        assertTrue(OnnxAccelerationSetup.hasCoreRuntimeFiles(customRuntime));

        Path config = root.resolve("configuration/escoria.properties");
        Files.createDirectories(config.getParent());
        Files.writeString(config, "onnx.provider=CUDA\nonnx.native.directory=" + customRuntime.toString().replace("\\", "\\\\") + "\n");
        AccelerationSetup generic = new OnnxAccelerationSetup(root);
        assertFalse(generic.canInstallManaged(null));
        assertEquals(customRuntime.toAbsolutePath().normalize(), generic.configuredDirectory().orElseThrow());
        assertEquals(customRuntime.toAbsolutePath().normalize(), generic.detectDirectory().orElseThrow());

        AccelerationSetup platform = AccelerationSetup.platformDefault(root);
        assertEquals(customRuntime.toAbsolutePath().normalize(), platform.configuredDirectory().orElseThrow());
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
