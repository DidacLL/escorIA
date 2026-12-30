package escoria.dashboard;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.SystemResources;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * OS-agnostic ONNX runtime configuration and owner-provided native runtime reuse.
 * Core verifies compatibility in a fresh process before activation.
 */
class OnnxAccelerationSetup implements AccelerationSetup {
    protected static final String PROVIDER = "onnx.provider";
    protected static final String DIRECTORY = "onnx.native.directory";
    protected static final String DEVICE = "onnx.device";

    protected final Path root;
    protected final Path configuration;
    protected final Path managedBase;
    private final AtomicReference<Process> activeProcess = new AtomicReference<>();

    OnnxAccelerationSetup(Path root) {
        this.root = root.toAbsolutePath().normalize();
        this.configuration = this.root.resolve("configuration").resolve("escoria.properties");
        this.managedBase = this.root.resolve("tools").resolve("onnx-cuda");
    }

    @Override
    public Optional<ManagedDownload> managedDownload(SystemResources resources) throws IOException {
        return Optional.empty();
    }

    @Override
    public Optional<Path> configuredDirectory() throws IOException {
        Map<String, String> settings = settings();
        if (!"CUDA".equalsIgnoreCase(settings.get(PROVIDER))) return Optional.empty();
        return settingsDirectory(settings).filter(OnnxAccelerationSetup::hasCoreRuntimeFiles);
    }

    @Override
    public Optional<Path> detectDirectory() throws IOException {
        Optional<Path> explicit = settingsDirectory(settings()).filter(OnnxAccelerationSetup::hasCoreRuntimeFiles);
        if (explicit.isPresent()) return explicit;
        Optional<Path> preferred = preferredManagedDirectory();
        if (preferred.isPresent() && isManagedRuntimeCandidate(preferred.get())) return preferred;
        if (Files.isDirectory(managedBase)) {
            try (var children = Files.list(managedBase)) {
                return children.filter(Files::isDirectory)
                    .filter(dir -> !ResourceFileTransfer.isStagingName(dir.getFileName().toString()))
                    .sorted(java.util.Comparator.comparing(dir -> dir.getFileName().toString()))
                    .filter(this::isManagedRuntimeCandidate)
                    .findFirst();
            }
        }
        return Optional.empty();
    }

    protected boolean isManagedRuntimeCandidate(Path directory) {
        return hasCoreRuntimeFiles(directory);
    }

    protected Optional<Path> preferredManagedDirectory() {
        return Optional.empty();
    }

    @Override
    public boolean useCpu(BooleanSupplier cancelled) throws IOException {
        synchronized (ConfigFileStore.class) {
            ResourceFileTransfer.checkCancelled(cancelled);
            if ("CPU".equalsIgnoreCase(settings().getOrDefault(PROVIDER, "CPU"))) return false;
            ConfigFileStore.writePropertyEntries(configuration, List.of(
                new ConfigFileStore.PropertyEntry(PROVIDER, "CPU", "", "", true)), "escorIA ONNX runtime");
            return true;
        }
    }

    @Override
    public Path useDirectory(Path path, BooleanSupplier cancelled) throws IOException {
        Map<String, String> original = settings();
        Path directory = path.toAbsolutePath().normalize();
        requireCoreRuntimeFiles(directory);
        // Owner-provided runtimes may depend on host-installed GPU libraries on the OS library path.
        probe(directory, device(original), false, cancelled);
        activate(directory, original, cancelled);
        return directory;
    }

    @Override
    public Path installManaged(Consumer<String> progress, BooleanSupplier cancelled) throws IOException {
        throw new IOException("Managed GPU runtime download is not available on "
            + System.getProperty("os.name", "this OS")
            + ". Select an existing compatible runtime directory instead.");
    }

    @Override
    public void cancelProcess() {
        SetupCommand.destroyProcessTree(activeProcess.get());
    }

    static boolean hasCoreRuntimeFiles(Path directory) {
        return directory != null && Files.isDirectory(directory)
            && Files.isRegularFile(directory.resolve(System.mapLibraryName("onnxruntime")))
            && Files.isRegularFile(directory.resolve(System.mapLibraryName("onnxruntime4j_jni")));
    }

    private static void requireCoreRuntimeFiles(Path directory) throws IOException {
        if (!hasCoreRuntimeFiles(directory)) {
            throw new IOException("Select a directory containing compatible ONNX Runtime native libraries ("
                + System.mapLibraryName("onnxruntime") + " and " + System.mapLibraryName("onnxruntime4j_jni") + ")");
        }
    }

    protected Path probeExecutable() throws IOException {
        Path executable = ApplicationPaths.findExecutable(ApplicationPaths.launcherDirectory(), ApplicationPaths.CORE_LAUNCHER);
        if (executable == null) executable = ApplicationPaths.findExecutable(root, ApplicationPaths.CORE_LAUNCHER);
        if (executable == null) throw new IOException("GPU runtime verification requires the installed escorIA Core launcher");
        return executable;
    }

    protected void probe(Path directory, int device, boolean isolateEnvironment, BooleanSupplier cancelled) throws IOException {
        Path executable = probeExecutable();
        Files.createDirectories(root);
        var builder = new ProcessBuilder(executable.toAbsolutePath().toString(), ApplicationPaths.ONNX_CUDA_PROBE_ARGUMENT,
            directory.toString(), Integer.toString(device)).directory(root.toFile());
        if (isolateEnvironment) {
            configureIsolatedEnvironment(builder, directory);
        }
        var result = SetupCommand.run(builder, 120, activeProcess, cancelled,
            "GPU runtime verification timed out", "GPU runtime setup cancelled");
        if (result.exitCode() != 0) {
            String detail = result.output().strip();
            if (detail.length() > 900) detail = detail.substring(detail.length() - 900);
            throw new IOException("GPU verification failed. Check the graphics driver and compatible ONNX runtime. " + detail);
        }
    }

    protected void configureIsolatedEnvironment(ProcessBuilder builder, Path directory) {
        // Platform-specific subclasses isolate managed bundle verification from host toolkits.
    }

    protected Map<String, String> settings() throws IOException {
        return Files.isRegularFile(configuration) ? ConfigFileStore.readProperties(configuration) : Map.of();
    }

    protected Optional<Path> settingsDirectory(Map<String, String> settings) {
        String directory = settings.get(DIRECTORY);
        if (directory == null || directory.isBlank()) return Optional.empty();
        try { return Optional.of(root.resolve(Path.of(directory)).normalize()); }
        catch (InvalidPathException invalid) { return Optional.empty(); }
    }

    protected static int device(Map<String, String> settings) throws IOException {
        try {
            int device = Integer.parseInt(settings.getOrDefault(DEVICE, "0"));
            if (device >= 0) return device;
        } catch (NumberFormatException invalid) { /* Report the configuration error below. */ }
        throw new IOException("The ONNX device setting must be a nonnegative GPU device index");
    }

    protected void activate(Path path, Map<String, String> original, BooleanSupplier cancelled) throws IOException {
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
