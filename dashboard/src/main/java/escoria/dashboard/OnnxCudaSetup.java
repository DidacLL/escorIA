package escoria.dashboard;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.SystemResources;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.zip.ZipFile;

/** Owner-selected Windows CUDA runtime provisioning. Core verifies it in a fresh process. */
final class OnnxCudaSetup {
    private static final String PROVIDER = "onnx.provider";
    private static final String DIRECTORY = "onnx.native.directory";
    private static final String DEVICE = "onnx.device";
    private static final String RUNTIME = "ort-1.22.0-cuda12.8-cudnn9.8";
    private static final String CUDA_REDIST = "https://developer.download.nvidia.com/compute/cuda/redist/";
    private static final String CUDNN_REDIST = "https://developer.download.nvidia.com/compute/cudnn/redist/";
    private static final String MAVEN = "https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime_gpu/1.22.0/";

    private record Archive(String name, String url, long bytes, String sha256, List<String> dlls) {}

    // Maven Central publishes the Java artifact checksum. NVIDIA publishes component sizes,
    // paths and checksums in redistrib_12.8.1.json and redistrib_9.8.0.json respectively.
    private static final List<Archive> ARCHIVES = List.of(
        new Archive("onnxruntime_gpu-1.22.0.jar", MAVEN + "onnxruntime_gpu-1.22.0.jar", 496249676L,
            "010050c8368f09a8adfc6542a7cbb7b14f598773d0f90b95dd2fff48c8bd6e1b",
            List.of("onnxruntime.dll", "onnxruntime4j_jni.dll", "onnxruntime_providers_cuda.dll", "onnxruntime_providers_shared.dll")),
        nvidia("cuda_cudart", "12.8.90", 3037735L,
            "4a39058fd8519444a81cfc7ae055d136f48d1a31ffa41ae255b35b2edd61e13b", "cudart64_12.dll"),
        nvidia("libcublas", "12.8.4.1", 563660944L,
            "57a470112cec7e112c95253dde8b3c7184d795dbd92b0bde77a4cb7f8c94c8aa", "cublas64_12.dll", "cublasLt64_12.dll"),
        nvidia("libcufft", "11.3.3.83", 190568498L,
            "cc6e0ba958cf23387b462017a24464c72bd901549046133f3d1ebcc3d7444c90", "cufft64_11.dll"),
        nvidia("cuda_nvrtc", "12.8.93", 305588898L,
            "a63302a077f0248a743a1a7caa7dbd80d0fac56c6cfa9c41fa05fac9b7e5eda5"),
        nvidia("libnvjitlink", "12.8.93", 257345522L,
            "5680b0a42ddf20f11705ca9c365d002f032ab876d3fe44382eeba633b558ccc0"),
        new Archive("cudnn-windows-x86_64-9.8.0.87_cuda12-archive.zip",
            CUDNN_REDIST + "cudnn/windows-x86_64/cudnn-windows-x86_64-9.8.0.87_cuda12-archive.zip", 675349654L,
            "d8a23705e3884b137b7e05449fb2b61bfa524e7cfc3fda80743d633f423c6ce4", List.of())
    );
    // Files verified for the self-contained managed Windows x64 CUDA 12.8 / cuDNN 9.8 download only.
    // Owner-provided ONNX runtimes are NOT constrained to these filenames; actual Core probe verifies compatibility.
    private static final List<String> MANAGED_REQUIRED = List.of("onnxruntime.dll", "onnxruntime4j_jni.dll",
        "onnxruntime_providers_cuda.dll", "onnxruntime_providers_shared.dll", "cudart64_12.dll",
        "cublas64_12.dll", "cublasLt64_12.dll", "cufft64_11.dll", "cudnn64_9.dll",
        "cudnn_adv64_9.dll", "cudnn_cnn64_9.dll", "cudnn_engines_precompiled64_9.dll",
        "cudnn_engines_runtime_compiled64_9.dll", "cudnn_graph64_9.dll", "cudnn_heuristic64_9.dll",
        "cudnn_ops64_9.dll", "nvrtc-builtins64_128.dll", "nvrtc64_120_0.dll", "nvJitLink_120_0.dll");
    private final Path root;
    private final Path configuration;
    private final Path base;
    private final AtomicReference<Process> activeProcess = new AtomicReference<>();

    OnnxCudaSetup(Path root) {
        this.root = root.toAbsolutePath().normalize();
        configuration = this.root.resolve("configuration/escoria.properties");
        base = this.root.resolve("tools/onnx-cuda");
    }

    private static Archive nvidia(String component, String version, long bytes, String digest, String... dlls) {
        String name = component + "-windows-x86_64-" + version + "-archive.zip";
        return new Archive(name, CUDA_REDIST + component + "/windows-x86_64/" + name, bytes, digest, List.of(dlls));
    }

    static boolean isSupported(SystemResources resources) {
        return windowsX64() && resources != null && resources.gpus().stream().anyMatch(OnnxCudaSetup::compatibleGpu);
    }

    static boolean canOfferInstall(SystemResources resources) {
        return windowsX64() && resources != null && resources.gpus().stream()
            .anyMatch(gpu -> gpu.vendor() == SystemResources.Gpu.Vendor.NVIDIA);
    }

    private static boolean windowsX64() {
        String architecture = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")
            && (architecture.equals("amd64") || architecture.equals("x86_64"));
    }

    private static boolean compatibleGpu(SystemResources.Gpu gpu) {
        if (gpu.vendor() != SystemResources.Gpu.Vendor.NVIDIA) return false;
        // CUDA 12.8 with cuDNN 9.8 supports Maxwell and later. The NVIDIA
        // support matrix specifies Windows driver 570.65 or later for this bundle.
        return atLeast(gpu.computeCapability(), 5.0) && atLeast(gpu.driverVersion(), 570.65);
    }

    private static boolean atLeast(String observed, double minimum) {
        if (observed == null || observed.isBlank()) return false; // Unknown compatibility is an owner choice.
        try { return Double.parseDouble(observed) >= minimum; }
        catch (NumberFormatException unknown) { return false; }
    }

    static long downloadBytes() {
        return ARCHIVES.stream().mapToLong(Archive::bytes).sum();
    }

    Optional<Path> configuredDirectory() throws IOException {
        Map<String, String> settings = settings();
        if (!"CUDA".equalsIgnoreCase(settings.get(PROVIDER))) return Optional.empty();
        return settingsDirectory(settings).filter(OnnxCudaSetup::hasCoreRuntimeFiles);
    }

    Optional<Path> detectDirectory() throws IOException {
        Optional<Path> explicit = settingsDirectory(settings()).filter(OnnxCudaSetup::hasCoreRuntimeFiles);
        if (explicit.isPresent()) return explicit;
        Path installed = base.resolve(RUNTIME);
        if (hasCoreRuntimeFiles(installed)) return Optional.of(installed);
        if (Files.isDirectory(base)) {
            try (var children = Files.list(base)) {
                return children.filter(OnnxCudaSetup::hasCoreRuntimeFiles).findFirst();
            }
        }
        return Optional.empty();
    }

    boolean useCpu(BooleanSupplier cancelled) throws IOException {
        synchronized (ConfigFileStore.class) {
            ResourceFileTransfer.checkCancelled(cancelled);
            if ("CPU".equalsIgnoreCase(settings().getOrDefault(PROVIDER, "CPU"))) return false;
            ConfigFileStore.writePropertyEntries(configuration, List.of(
                new ConfigFileStore.PropertyEntry(PROVIDER, "CPU", "", "", true)), "escorIA ONNX runtime");
            return true;
        }
    }

    Path useDirectory(Path path, BooleanSupplier cancelled) throws IOException {
        Map<String, String> original = settings();
        Path directory = path.toAbsolutePath().normalize();
        requireCoreRuntimeFiles(directory);
        // Owner-provided runtimes may depend on host-installed CUDA/cuDNN libraries on the OS library path.
        probe(directory, device(original), false, cancelled);
        activate(directory, original, cancelled);
        return directory;
    }

    Path install(Consumer<String> progress, BooleanSupplier cancelled) throws IOException {
        probeExecutable();
        Map<String, String> original = settings();
        Files.createDirectories(base);
        Path destination = base.resolve(RUNTIME);
        if (hasManagedBundleFiles(destination)) {
            progress.accept("Checking existing ONNX CUDA runtime");
            boolean healthy = false;
            try {
                probe(destination, device(original), true, cancelled);
                healthy = true;
            } catch (IOException failed) {
                // Leave the previous installation untouched while attempting a fresh copy.
                progress.accept("Existing runtime could not be activated. Preparing another copy.");
            }
            if (healthy) {
                activate(destination, original, cancelled);
                return destination;
            }
        }
        if (Files.exists(destination)) destination = base.resolve(RUNTIME + "-" + UUID.randomUUID());
        // The extracted libraries occupy 2.67 GB and the largest archive 0.68 GB.
        if (Files.getFileStore(base).getUsableSpace() < 3_400_000_000L) {
            throw new IOException("ONNX CUDA setup requires approximately 3.4 GB of free disk space");
        }
        Path staging = Files.createTempDirectory(base, "setup-");
        Path nativeFiles = Files.createDirectory(staging.resolve("native"));
        boolean published = false;
        boolean activated = false;
        try (var client = ResourceFileTransfer.httpClient()) {
            for (Archive archive : ARCHIVES) {
                ResourceFileTransfer.checkCancelled(cancelled);
                Path packed = ResourceFileTransfer.safeChild(staging, archive.name());
                progress.accept("Downloading " + archive.name());
                ResourceFileTransfer.download(client, URI.create(archive.url()), packed, archive.bytes(), archive.sha256(),
                    bytes -> progress.accept("Downloading " + archive.name() + " — " + ResourceFileTransfer.formatBytes(bytes)
                        + " / " + ResourceFileTransfer.formatBytes(archive.bytes())), cancelled);
                progress.accept("Extracting " + archive.name());
                extractRuntimeFiles(archive, packed, nativeFiles, cancelled);
                Files.delete(packed);
            }
            if (!hasManagedBundleFiles(nativeFiles)) {
                throw new IOException("Managed ONNX CUDA bundle is incomplete after extraction");
            }
            progress.accept("Checking ONNX CUDA runtime on this GPU");
            probe(nativeFiles, device(original), true, cancelled);
            ResourceFileTransfer.checkCancelled(cancelled);
            ResourceFileTransfer.moveDirectory(nativeFiles, destination);
            published = true;
            activate(destination, original, cancelled);
            activated = true;
            return destination;
        } finally {
            ResourceFileTransfer.deleteTree(staging);
            if (published && !activated) ResourceFileTransfer.deleteTree(destination);
        }
    }

    /** Keep native binaries and notices only. The GPU Java binding is the same API as Core's existing binding. */
    private static void extractRuntimeFiles(Archive archive, Path packed, Path destination,
                                            BooleanSupplier cancelled) throws IOException {
        boolean javaPackage = archive.name().endsWith(".jar");
        Path notices = Files.createDirectories(destination.resolve("licenses").resolve(archive.name()));
        int extracted = 0;
        try (ZipFile zip = new ZipFile(packed.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ResourceFileTransfer.checkCancelled(cancelled);
                var entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                String leaf = name.substring(name.lastIndexOf('/') + 1);
                String lower = leaf.toLowerCase(Locale.ROOT);
                boolean nativeDll = javaPackage ? name.startsWith("ai/onnxruntime/native/win-x64/")
                    : name.contains("/bin/");
                nativeDll &= lower.endsWith(".dll") && (archive.dlls().isEmpty() || archive.dlls().contains(leaf));
                boolean notice = lower.startsWith("license") || lower.startsWith("thirdpartynotices");
                if (!nativeDll && !notice) continue;
                Path target = ResourceFileTransfer.safeChild(nativeDll ? destination : notices, leaf);
                try (var input = zip.getInputStream(entry);
                     var output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        ResourceFileTransfer.checkCancelled(cancelled);
                        output.write(buffer, 0, count);
                    }
                }
                if (nativeDll) extracted++;
            }
        }
        if (extracted == 0) throw new IOException("No native runtime libraries found in " + archive.name());
        if (javaPackage) {
            try (var license = OnnxCudaSetup.class.getResourceAsStream("onnx-runtime-license.txt")) {
                if (license == null) throw new IOException("Missing ONNX Runtime license notice");
                Files.copy(license, notices.resolve("LICENSE"));
            }
        }
        Files.writeString(notices.resolve("source.txt"), archive.url() + "\nSHA-256: " + archive.sha256() + "\n");
    }

    static boolean hasCoreRuntimeFiles(Path directory) {
        return directory != null && Files.isDirectory(directory)
            && Files.isRegularFile(directory.resolve(System.mapLibraryName("onnxruntime")))
            && Files.isRegularFile(directory.resolve(System.mapLibraryName("onnxruntime4j_jni")));
    }

    private static boolean hasManagedBundleFiles(Path directory) {
        return Files.isDirectory(directory)
            && MANAGED_REQUIRED.stream().allMatch(name -> Files.isRegularFile(directory.resolve(name)));
    }

    private static void requireCoreRuntimeFiles(Path directory) throws IOException {
        if (!hasCoreRuntimeFiles(directory)) {
            throw new IOException("Select a directory containing compatible ONNX Runtime native libraries ("
                + System.mapLibraryName("onnxruntime") + " and " + System.mapLibraryName("onnxruntime4j_jni") + ")");
        }
    }

    private Path probeExecutable() throws IOException {
        Path executable = ApplicationPaths.findExecutable(ApplicationPaths.launcherDirectory(), ApplicationPaths.CORE_LAUNCHER);
        if (executable == null) executable = ApplicationPaths.findExecutable(root, ApplicationPaths.CORE_LAUNCHER);
        if (executable == null) throw new IOException("ONNX CUDA setup requires the installed escorIA Core launcher");
        return executable;
    }

    private void probe(Path directory, int device, boolean isolatePath, BooleanSupplier cancelled) throws IOException {
        Path executable = probeExecutable();
        Files.createDirectories(root);
        var builder = new ProcessBuilder(executable.toAbsolutePath().toString(), ApplicationPaths.ONNX_CUDA_PROBE_ARGUMENT,
            directory.toString(), Integer.toString(device)).directory(root.toFile());
        if (isolatePath && File.separatorChar == '\\') {
            // Isolate self-contained managed bundle verification from any host developer CUDA installation on PATH.
            var environment = builder.environment();
            String windows = environment.get("SystemRoot");
            if (windows == null || windows.isBlank()) windows = "C:\\Windows";
            environment.put("PATH", directory + File.pathSeparator + Path.of(windows, "System32")
                + File.pathSeparator + windows);
        }
        var result = ResourceFileTransfer.runCommand(builder, 120, activeProcess, cancelled,
            "ONNX CUDA verification timed out", "ONNX CUDA setup cancelled");
        if (result.exitCode() != 0) {
            String detail = result.output().strip();
            if (detail.length() > 900) detail = detail.substring(detail.length() - 900);
            throw new IOException("GPU verification failed. Check the NVIDIA driver and compatible ONNX/CUDA runtime. " + detail);
        }
    }

    void cancelProcess() {
        Process process = activeProcess.get();
        if (process != null && process.isAlive()) process.destroyForcibly();
    }

    private Map<String, String> settings() throws IOException {
        return Files.isRegularFile(configuration) ? ConfigFileStore.readProperties(configuration) : Map.of();
    }

    private Optional<Path> settingsDirectory(Map<String, String> settings) {
        String directory = settings.get(DIRECTORY);
        if (directory == null || directory.isBlank()) return Optional.empty();
        try { return Optional.of(root.resolve(Path.of(directory)).normalize()); }
        catch (InvalidPathException invalid) { return Optional.empty(); }
    }

    private static int device(Map<String, String> settings) throws IOException {
        try {
            int device = Integer.parseInt(settings.getOrDefault(DEVICE, "0"));
            if (device >= 0) return device;
        } catch (NumberFormatException invalid) { /* Report the configuration error below. */ }
        throw new IOException("The ONNX device setting must be a nonnegative GPU device index");
    }

    private void activate(Path path, Map<String, String> original, BooleanSupplier cancelled) throws IOException {
        synchronized (ConfigFileStore.class) {
            ResourceFileTransfer.checkCancelled(cancelled);
            Map<String, String> current = settings();
            for (String key : List.of(PROVIDER, DIRECTORY, DEVICE)) {
                if (!Objects.equals(current.get(key), original.get(key))) {
                    throw new IOException("The owner's newer ONNX runtime settings were preserved");
                }
            }
            Path value = path.startsWith(root) ? root.relativize(path) : path;
            ConfigFileStore.writePropertyEntries(configuration, List.of(
                new ConfigFileStore.PropertyEntry(DIRECTORY, value.toString(), "", "", true),
                new ConfigFileStore.PropertyEntry(PROVIDER, "CUDA", "", "", true)), "escorIA ONNX runtime");
        }
    }
}
