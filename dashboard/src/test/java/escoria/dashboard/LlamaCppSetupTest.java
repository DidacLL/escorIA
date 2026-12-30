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
    void cudaManagedInstallIsNotGatedOnGpuProbeObservation() throws IOException {
        var cudaSetup = new WindowsOnnxCudaSetup(root);
        var noGpus = new SystemResources(
            new SystemResources.Installed(8, 16L * 1024 * 1024 * 1024),
            new SystemResources.Available(null, 8L * 1024 * 1024 * 1024, null),
            List.of(),
            false
        );
        var offer = cudaSetup.managedDownload(noGpus);
        assertEquals(WindowsOnnxCudaSetup.isSupportedPlatform(), offer.isPresent());
        assertFalse(offer.map(AccelerationSetup.ManagedDownload::recommended).orElse(false));
        if (offer.isPresent()) {
            Path catalog = root.resolve("configuration").resolve(AccelerationSetup.CATALOG_FILE);
            Files.writeString(catalog, "{\"runtimeId\":\"owner\",\"archives\":[]}");
            assertTrue(cudaSetup.managedDownload(noGpus).isEmpty());
        }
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
    void onnxCudaChecksumManifestRequiresFullRequiredLibraryCoverageAndDetectsDamage() throws Exception {
        Path bundle = Files.createDirectories(root.resolve("tools/onnx-cuda/ort-cuda"));
        byte[] bytesA = {1, 2, 3, 4};
        byte[] bytesB = {5, 6, 7, 8};
        Files.write(bundle.resolve("onnxruntime.dll"), bytesA);
        Files.write(bundle.resolve("onnxruntime_providers_cuda.dll"), bytesB);
        var catalog = new WindowsOnnxCudaSetup.BundleCatalog(
            "ort-cuda", "7.0", "550.0", 0L,
            List.of("onnxruntime.dll", "onnxruntime_providers_cuda.dll"),
            List.of()
        );
        assertNull(WindowsOnnxCudaSetup.checkBundleChecksums(bundle, catalog, () -> false));

        var digest = java.security.MessageDigest.getInstance("SHA-256");
        String shaA = java.util.HexFormat.of().formatHex(digest.digest(bytesA));
        String shaB = java.util.HexFormat.of().formatHex(digest.digest(bytesB));

        // A manifest covering only one of the required libraries must not validate as intact.
        Files.writeString(bundle.resolve("checksums.sha256"), "onnxruntime.dll=" + shaA + "\n");
        assertEquals(Boolean.FALSE, WindowsOnnxCudaSetup.checkBundleChecksums(bundle, catalog, () -> false));

        // Full coverage matching every required library validates as intact.
        Files.writeString(bundle.resolve("checksums.sha256"),
            "onnxruntime.dll=" + shaA + "\nonnxruntime_providers_cuda.dll=" + shaB + "\n");
        assertEquals(Boolean.TRUE, WindowsOnnxCudaSetup.checkBundleChecksums(bundle, catalog, () -> false));

        // Corrupting any required DLL marks the bundle damaged.
        Files.write(bundle.resolve("onnxruntime_providers_cuda.dll"), new byte[]{9, 9, 9, 9});
        assertEquals(Boolean.FALSE, WindowsOnnxCudaSetup.checkBundleChecksums(bundle, catalog, () -> false));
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
        assertTrue(generic.managedDownload(null).isEmpty());
        assertEquals(customRuntime.toAbsolutePath().normalize(), generic.configuredDirectory().orElseThrow());
        assertEquals(customRuntime.toAbsolutePath().normalize(), generic.detectDirectory().orElseThrow());

        AccelerationSetup platform = AccelerationSetup.platformDefault(root);
        assertEquals(customRuntime.toAbsolutePath().normalize(), platform.configuredDirectory().orElseThrow());

        // detectDirectory() ignores interrupted staging directories under tools/onnx-cuda.
        Path freshRoot = root.resolve("staging-check");
        Path staging = Files.createDirectories(freshRoot.resolve("tools/onnx-cuda/setup-aborted"));
        Files.write(staging.resolve(System.mapLibraryName("onnxruntime")), new byte[]{1});
        Files.write(staging.resolve(System.mapLibraryName("onnxruntime4j_jni")), new byte[]{1});
        assertTrue(new OnnxAccelerationSetup(freshRoot).detectDirectory().isEmpty());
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
