package escoria.dashboard;

import escoria.protocol.SystemResources;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import tools.jackson.databind.json.JsonMapper;

/** Optional llama.cpp provisioning in the owner-facing setup, independent of Operations. */
final class LlamaCppSetup {
    private static final String BINARY = "llama.binary";
    private static final String MODEL = "llama.model";
    private static final String CATALOG = "llama-recommendations.json";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final Path root;
    private final Path configuration;
    private final AtomicReference<Process> activeProcess = new AtomicReference<>();

    record Archive(String name, String url, long bytes, String sha256) {
        Archive {
            Objects.requireNonNull(name);
            Objects.requireNonNull(url);
            if (bytes <= 0 || sha256 == null || sha256.isBlank()) {
                throw new IllegalArgumentException("Runtime archives require size and SHA-256");
            }
        }
    }
    record CudaCompatibility(String minimumComputeCapability, String maximumComputeCapability, String minimumDriverVersion) {
        boolean matches(SystemResources.Gpu gpu) {
            if (gpu.vendor() != SystemResources.Gpu.Vendor.NVIDIA) return false;
            if (minimumComputeCapability != null && !minimumComputeCapability.isBlank()
                && !versionAtLeast(gpu.computeCapability(), minimumComputeCapability)) return false;
            if (maximumComputeCapability != null && !maximumComputeCapability.isBlank()
                && !versionAtLeast(maximumComputeCapability, gpu.computeCapability())) return false;
            if (minimumDriverVersion != null && !minimumDriverVersion.isBlank()
                && !versionAtLeast(gpu.driverVersion(), minimumDriverVersion)) return false;
            return true;
        }
    }

    record RuntimeOption(String id, String title, String architecture, String backend,
                         CudaCompatibility cudaCompatibility, List<Archive> archives) {
        RuntimeOption {
            Objects.requireNonNull(id);
            Objects.requireNonNull(title);
            Objects.requireNonNull(architecture);
            Objects.requireNonNull(backend);
            archives = List.copyOf(archives);
            if (archives.isEmpty()) throw new IllegalArgumentException("Runtime archives are required");
        }
        long bytes() { return archives.stream().mapToLong(Archive::bytes).sum(); }
    }
    record ModelOption(String title, String repository, String file, long bytes,
                       long minimumAvailableMemoryBytes, Long minimumAvailableGpuMemoryBytes, String license) {
        ModelOption {
            Objects.requireNonNull(title);
            Objects.requireNonNull(repository);
            Objects.requireNonNull(license);
            if (bytes <= 0 || minimumAvailableMemoryBytes < 0
                || (minimumAvailableGpuMemoryBytes != null && minimumAvailableGpuMemoryBytes < 0))
                throw new IllegalArgumentException("Invalid model estimates");
        }
    }
    record Catalog(List<RuntimeOption> runtimes, List<ModelOption> models) {
        Catalog {
            runtimes = List.copyOf(runtimes);
            models = List.copyOf(models);
        }
    }

    LlamaCppSetup(Path root) {
        this.root = root.toAbsolutePath().normalize();
        configuration = this.root.resolve("configuration").resolve("escoria.properties");
    }

    Catalog catalog() throws IOException {
        Path file = configuration.getParent().resolve(CATALOG);
        Files.createDirectories(file.getParent());
        if (Files.notExists(file)) {
            try (InputStream template = LlamaCppSetup.class.getResourceAsStream(CATALOG)) {
                if (template == null) throw new IOException("Missing llama.cpp recommendations");
                try { Files.copy(template, file); }
                catch (FileAlreadyExistsException anotherSetup) { /* Another setup initialized it. */ }
            }
        }
        try (InputStream input = Files.newInputStream(file)) {
            return JSON.readValue(input, Catalog.class);
        } catch (RuntimeException malformed) {
            throw new IOException("Invalid llama.cpp recommendations in " + file, malformed);
        }
    }

    static List<RuntimeOption> runtimes(Catalog catalog) {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) return List.of();
        String architecture = switch (System.getProperty("os.arch", "").toLowerCase(Locale.ROOT)) {
            case "amd64", "x86_64" -> "x64";
            case "aarch64", "arm64" -> "arm64";
            default -> "";
        };
        return catalog.runtimes().stream().filter(option -> architecture.equals(option.architecture())).toList();
    }

    static RuntimeOption recommendedRuntime(List<RuntimeOption> options, SystemResources resources) {
        if (options == null || options.isEmpty()) return null;
        if (resources != null && resources.gpuObservationComplete()) {
            var accelerated = options.stream()
                .filter(option -> option.cudaCompatibility() != null && "CUDA".equalsIgnoreCase(option.backend()))
                .filter(option -> resources.gpus().stream().anyMatch(option.cudaCompatibility()::matches))
                .findFirst();
            if (accelerated.isPresent()) return accelerated.get();
            if (!resources.gpus().isEmpty()) {
                var vulkan = options.stream().filter(option -> "Vulkan".equalsIgnoreCase(option.backend())).findFirst();
                if (vulkan.isPresent()) return vulkan.get();
            }
        }
        return options.stream().filter(option -> "CPU".equalsIgnoreCase(option.backend())).findFirst()
            .orElse(options.getFirst());
    }

    private static boolean versionAtLeast(String actual, String minimum) {
        if (actual == null || minimum == null) return false;
        try {
            String[] a = actual.split("\\.");
            String[] b = minimum.split("\\.");
            for (int i = 0; i < Math.max(a.length, b.length); i++) {
                int left = i < a.length ? Integer.parseInt(a[i]) : 0;
                int right = i < b.length ? Integer.parseInt(b[i]) : 0;
                if (left != right) return left > right;
            }
            return true;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    static ModelOption recommendedModel(List<ModelOption> models, SystemResources resources) {
        return recommendedModel(models, resources, null);
    }

    static ModelOption recommendedModel(List<ModelOption> models, SystemResources resources, RuntimeOption runtime) {
        Long memory = resources == null || resources.available() == null ? null : resources.available().freeMemoryBytes();
        if (memory == null && resources != null && resources.installed() != null) memory = resources.installed().memoryBytes();
        long available = memory == null ? 0L : memory;
        Long freeDisk = resources == null || resources.available() == null || resources.available().disk() == null
            ? null : resources.available().disk().usableBytes();
        var candidates = models.stream().filter(model -> freeDisk == null || model.bytes() <= freeDisk)
            .filter(model -> model.minimumAvailableMemoryBytes() <= available).toList();
        if (runtime != null && !"CPU".equalsIgnoreCase(runtime.backend()) && resources != null) {
            long availableVram = resources.gpus().stream()
                .filter(gpu -> runtime.cudaCompatibility() == null || runtime.cudaCompatibility().matches(gpu))
                .map(gpu -> gpu.freeMemoryBytes() == null ? gpu.totalMemoryBytes() : gpu.freeMemoryBytes())
                .filter(Objects::nonNull).mapToLong(Long::longValue).max().orElse(0L);
            var fullyOffloaded = candidates.stream().filter(model -> model.minimumAvailableGpuMemoryBytes() != null
                && model.minimumAvailableGpuMemoryBytes() <= availableVram)
                .max(Comparator.comparingLong(ModelOption::minimumAvailableMemoryBytes));
            if (fullyOffloaded.isPresent()) return fullyOffloaded.get();
        }
        // If no model fits entirely in VRAM, llama.cpp may distribute its layers across CPU and GPU.
        return candidates.stream().max(Comparator.comparingLong(ModelOption::minimumAvailableMemoryBytes))
            .orElseGet(() -> models.stream().filter(model -> freeDisk == null || model.bytes() <= freeDisk)
                .min(Comparator.comparingLong(ModelOption::minimumAvailableMemoryBytes)).orElse(null));
    }

    Optional<Path> configuredBinary() throws IOException {
        return readSetting(BINARY).filter(Files::isRegularFile);
    }

    Optional<Path> configuredModel() throws IOException {
        return readSetting(MODEL).filter(Files::isRegularFile);
    }

    Optional<Path> detectBinary() throws IOException {
        var configured = configuredBinary();
        if (configured.isPresent()) return configured.map(LlamaCppSetup::unifiedBinaryIfAvailable);
        Path managed = root.resolve("tools").resolve("llama.cpp");
        if (Files.isDirectory(managed)) {
            var installed = findUnified(managed);
            if (installed.isPresent()) return installed;
        }
        String environment = System.getenv("PATH");
        if (environment == null) return Optional.empty();
        for (String directory : environment.split(java.io.File.pathSeparator)) {
            if (directory.isBlank()) continue;
            try {
                Path candidate = Path.of(directory.strip().replace("\"", ""));
                for (String name : List.of("llama.exe", "llama", "llama-cli.exe", "llama-cli")) {
                    Path file = candidate.resolve(name);
                    if (Files.isRegularFile(file) && Files.isExecutable(file)) return Optional.of(file.toAbsolutePath().normalize());
                }
            } catch (InvalidPathException invalid) {
                // An invalid PATH item cannot identify a local executable.
            }
        }
        return Optional.empty();
    }

    private static Path unifiedBinaryIfAvailable(Path existing) {
        Path parent = existing.toAbsolutePath().getParent();
        if (parent == null) return existing;
        for (String name : List.of("llama.exe", "llama")) {
            Path sibling = parent.resolve(name);
            if (Files.isRegularFile(sibling) && Files.isExecutable(sibling)) return sibling;
        }
        return existing;
    }

    Path useBinary(Path binary) throws IOException {
        return useBinary(binary, () -> false);
    }

    Path useBinary(Path binary, BooleanSupplier cancelled) throws IOException {
        String original = readSettingValue(BINARY);
        Path path = unifiedBinaryIfAvailable(binary.toAbsolutePath().normalize());
        if (!Files.isRegularFile(path) || !Files.isExecutable(path)) {
            throw new IOException("Select an existing llama.cpp executable");
        }
        checkExistingBinary(path, cancelled);
        ResourceFileTransfer.checkCancelled(cancelled);
        writeSettingIfUnchanged(BINARY, path, original);
        return path;
    }

    record ModelActivation(Path model, boolean gpuOffloaded) {}

    Path useModel(Path model) throws IOException {
        Path path = model.toAbsolutePath().normalize();
        verifyModel(path);
        writeSetting(MODEL, path);
        return path;
    }

    ModelActivation useModel(Path model, Path binary, RuntimeOption runtime, Consumer<String> progress,
                             BooleanSupplier cancelled) throws IOException {
        Path path = model.toAbsolutePath().normalize();
        String originalBinary = readSettingValue(BINARY);
        String originalModel = readSettingValue(MODEL);
        verifyModel(path);
        boolean offloaded = checkInference(runtime, binary, path, progress, cancelled);
        ResourceFileTransfer.checkCancelled(cancelled);
        writeVerifiedResources(binary, path, originalBinary, originalModel);
        return new ModelActivation(path, offloaded);
    }

    private static void verifyModel(Path path) throws IOException {
        if (!Files.isRegularFile(path)) throw new IOException("Select an existing GGUF model file");
        try (InputStream input = Files.newInputStream(path)) {
            if (!java.util.Arrays.equals(input.readNBytes(4), new byte[] {'G', 'G', 'U', 'F'})) {
                throw new IOException("The selected file is not a GGUF model: " + path.getFileName());
            }
        }
    }

    Path installRuntime(RuntimeOption option, Consumer<String> progress, BooleanSupplier cancelled) throws IOException {
        return installRuntime(option, progress, cancelled, true);
    }

    Path installRuntime(RuntimeOption option, Consumer<String> progress, BooleanSupplier cancelled, boolean activate) throws IOException {
        String originalSetting = readSettingValue(BINARY);
        Path base = root.resolve("tools").resolve("llama.cpp");
        Files.createDirectories(base);
        Path destination = ResourceFileTransfer.safeChild(base, option.id());
        if (Files.isDirectory(destination)) {
            var existing = findUnified(destination);
            if (existing.isPresent()) {
                progress.accept("Checking existing " + option.title());
                try {
                    checkRuntime(existing.get(), option, cancelled);
                    if (activate) writeSettingIfUnchanged(BINARY, existing.get(), originalSetting);
                    return existing.get();
                } catch (IOException failed) {
                    // Leave any damaged or incompatible existing directory untouched and install into a fresh folder.
                    progress.accept("Existing runtime could not be verified. Preparing a fresh copy.");
                }
            }
            destination = ResourceFileTransfer.safeChild(base, option.id() + "-" + UUID.randomUUID());
        } else if (Files.exists(destination)) {
            destination = ResourceFileTransfer.safeChild(base, option.id() + "-" + UUID.randomUUID());
        }
        Path staging = Files.createTempDirectory(base, "setup-");
        Path unpacked = Files.createDirectory(staging.resolve("runtime"));
        boolean published = false;
        boolean activated = false;
        try (var client = ResourceFileTransfer.httpClient()) {
            for (Archive archive : option.archives()) {
                ResourceFileTransfer.checkCancelled(cancelled);
                Path downloaded = ResourceFileTransfer.safeChild(staging, archive.name());
                if (archive.bytes() <= 0 || archive.sha256() == null || archive.sha256().isBlank()) {
                    throw new IOException("The runtime catalog must specify archive size and digest");
                }
                progress.accept("Downloading " + archive.name());
                ResourceFileTransfer.download(client, URI.create(archive.url()), downloaded, archive.bytes(), archive.sha256(),
                    bytes -> progress.accept("Downloading " + archive.name() + " — " + ResourceFileTransfer.formatBytes(bytes) + " / " + ResourceFileTransfer.formatBytes(archive.bytes())), cancelled);
                progress.accept("Extracting " + archive.name());
                ResourceFileTransfer.extractZip(downloaded, unpacked, bytes -> {}, cancelled);
                Files.delete(downloaded);
            }
            Path executable = findUnified(unpacked).orElseThrow(() -> new IOException("The selected release does not contain llama.exe"));
            progress.accept("Checking " + option.title() + " compatibility");
            checkRuntime(executable, option, cancelled);
            Path relative = unpacked.relativize(executable);
            ResourceFileTransfer.moveDirectory(unpacked, destination);
            published = true;
            ResourceFileTransfer.checkCancelled(cancelled);
            Path installed = destination.resolve(relative);
            if (activate) {
                writeSettingIfUnchanged(BINARY, installed, originalSetting);
                activated = true;
            }
            return installed;
        } finally {
            ResourceFileTransfer.deleteTree(staging);
            if (published && activate && !activated) ResourceFileTransfer.deleteTree(destination);
        }
    }

    private static Optional<Path> findUnified(Path base) throws IOException {
        try (var files = Files.walk(base)) {
            return files.filter(Files::isRegularFile).filter(path -> {
                String name = path.getFileName().toString();
                return name.equalsIgnoreCase("llama.exe") || name.equals("llama");
            }).findFirst();
        }
    }

    private void checkExistingBinary(Path binary, BooleanSupplier cancelled) throws IOException {
        String version = runRuntimeCommand(binary, List.of("--version"), cancelled);
        if (!version.toLowerCase(Locale.ROOT).contains("version:")) {
            throw new IOException("The selected executable did not report a llama.cpp version: " + binary.getFileName());
        }
        boolean legacyCli = binary.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("llama-cli");
        runRuntimeCommand(binary, legacyCli ? List.of("--list-devices") : List.of("cli", "--list-devices"), cancelled);
    }

    private void checkRuntime(Path binary, RuntimeOption option, BooleanSupplier cancelled) throws IOException {
        String version = runRuntimeCommand(binary, List.of("--version"), cancelled);
        if (!version.toLowerCase(Locale.ROOT).contains("version:")) {
            throw new IOException("The selected llama.cpp release did not report a valid version");
        }
        if (!"CPU".equalsIgnoreCase(option.backend())) {
            String devices = runRuntimeCommand(binary, List.of("cli", "--list-devices"), cancelled);
            if (!devices.lines().anyMatch(line -> line.strip().matches("(?i)" + option.backend() + "\\d+: .*"))) {
                throw new IOException("The selected llama.cpp release could not access a compatible " + option.backend() + " device");
            }
        }
    }

    /** Verifies a real 1-token completion; returns whether GPU offload occurred (always true for CPU). */
    boolean checkInference(RuntimeOption option, Path binary, Path model, Consumer<String> progress,
                           BooleanSupplier cancelled) throws IOException {
        String label = option == null ? binary.getFileName().toString() : option.title();
        progress.accept("Checking the model with " + label);
        boolean legacyCli = binary.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("llama-cli");
        boolean gpuBackend = option != null && !"CPU".equalsIgnoreCase(option.backend());
        var arguments = new ArrayList<String>();
        if (!legacyCli) arguments.add("completion");
        arguments.addAll(List.of("-m", model.toString(), "-p", "Hello", "-c", "512", "-n", "1", "--no-warmup", "-no-cnv", "--verbose"));
        if (gpuBackend) {
            arguments.addAll(List.of("-ngl", "auto"));
        }
        String output = runRuntimeCommand(binary, arguments, cancelled);
        if (!gpuBackend) return true;
        return output.matches("(?s).*offloaded [1-9]\\d*/\\d+ layers to GPU.*");
    }

    private String runRuntimeCommand(Path binary, List<String> arguments, BooleanSupplier cancelled) throws IOException {
        var command = new ArrayList<String>();
        command.add(binary.toString());
        command.addAll(arguments);
        var builder = new ProcessBuilder(command).directory(binary.getParent().toFile());
        configureManagedPath(builder, binary);
        var result = ResourceFileTransfer.runCommand(builder, 90, activeProcess, cancelled,
            "llama.cpp compatibility check timed out", "llama.cpp setup cancelled");
        if (result.exitCode() != 0) {
            String detail = result.output().strip();
            if (detail.length() > 400) detail = detail.substring(detail.length() - 400);
            throw new IOException("llama.cpp could not run on this computer (exit " + result.exitCode() + ")"
                + (detail.isBlank() ? "" : ": " + detail));
        }
        return result.output();
    }

    /** The official CLI resolves and downloads this model. Its standard cache remains reusable. */
    Path downloadModel(Path binary, String repository, String file, Consumer<String> progress,
                       BooleanSupplier cancelled) throws IOException {
        return downloadModelWithResult(binary, repository, file, progress, cancelled, null).model();
    }

    ModelActivation downloadModelWithResult(Path binary, String repository, String file, Consumer<String> progress,
                                            BooleanSupplier cancelled, RuntimeOption verification) throws IOException {
        if (repository == null || repository.isBlank()) throw new IOException("Enter a Hugging Face model repository");
        String originalSetting = readSettingValue(MODEL);
        String originalBinary = readSettingValue(BINARY);
        Path executable = unifiedBinaryIfAvailable(binary.toAbsolutePath().normalize());
        if (!Files.isRegularFile(executable)) throw new IOException("Select or install llama.cpp first");
        if (executable.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("llama-cli")) {
            throw new IOException("This installation uses the older llama-cli executable. Install a release with the llama download command, or reuse a local GGUF.");
        }
        var arguments = new ArrayList<>(List.of(executable.toString(), "download", "-hf", repository.strip(), "--no-mmproj"));
        if (file != null && !file.isBlank()) { arguments.add("--hf-file"); arguments.add(file); }
        Path log = Files.createTempFile("escoria-llama-download-", ".log");
        Process process = null;
        try {
            progress.accept("Downloading with llama.cpp — " + repository);
            var builder = new ProcessBuilder(arguments).directory(executable.getParent().toFile())
                .redirectError(log.toFile());
            configureManagedPath(builder, executable);
            process = builder.start();
            activeProcess.set(process);
            ResourceFileTransfer.checkCancelled(cancelled);
            String result = null;
            try (var output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = output.readLine()) != null) {
                    ResourceFileTransfer.checkCancelled(cancelled);
                    if (!line.isBlank()) result = line.strip();
                }
            }
            ResourceFileTransfer.checkCancelled(cancelled);
            if (process.waitFor() != 0 || result == null) {
                String error = "";
                try (var reader = Files.newBufferedReader(log, StandardCharsets.UTF_8)) {
                    String line;
                    while ((line = reader.readLine()) != null) if (!line.isBlank()) error = line;
                }
                throw new IOException("llama.cpp did not complete the download" + (error.isBlank() ? "" : ": " + error));
            }
            ResourceFileTransfer.checkCancelled(cancelled);
            Path model = Path.of(result).toAbsolutePath().normalize();
            verifyModel(model);
            boolean offloaded = verification == null || checkInference(verification, executable, model, progress, cancelled);
            ResourceFileTransfer.checkCancelled(cancelled);
            if (verification == null) writeSettingIfUnchanged(MODEL, model, originalSetting);
            else writeVerifiedResources(executable, model, originalBinary, originalSetting);
            return new ModelActivation(model, offloaded);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CancellationException("Model download cancelled");
        } finally {
            if (process != null) {
                activeProcess.compareAndSet(process, null);
                if (process.isAlive()) {
                    process.descendants().forEach(ProcessHandle::destroyForcibly);
                    process.destroyForcibly();
                }
            }
            Files.deleteIfExists(log);
        }
    }

    /** A managed runtime must find its own native libraries independently of installed toolkits. */
    private void configureManagedPath(ProcessBuilder builder, Path binary) {
        if (!binary.startsWith(root.resolve("tools").resolve("llama.cpp")) || java.io.File.separatorChar != '\\') return;
        String systemRoot = builder.environment().get("SystemRoot");
        if (systemRoot == null || systemRoot.isBlank()) return;
        builder.environment().put("PATH", binary.getParent() + ";" + Path.of(systemRoot, "System32") + ";" + systemRoot);
    }

    private void writeVerifiedResources(Path binary, Path model, String originalBinary, String originalModel) throws IOException {
        synchronized (ConfigFileStore.class) {
            ensureSettingUnchanged(BINARY, binary, originalBinary);
            ensureSettingUnchanged(MODEL, model, originalModel);
            Path binaryValue = binary.startsWith(root) ? root.relativize(binary) : binary;
            Path modelValue = model.startsWith(root) ? root.relativize(model) : model;
            ConfigFileStore.writePropertyEntries(configuration, List.of(
                new ConfigFileStore.PropertyEntry(BINARY, binaryValue.toString(), "", "", true),
                new ConfigFileStore.PropertyEntry(MODEL, modelValue.toString(), "", "", true)), "escorIA settings");
        }
    }

    void cancelProcess() {
        Process process = activeProcess.get();
        if (process != null && process.isAlive()) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        }
    }

    private Optional<Path> readSetting(String key) throws IOException {
        String value = readSettingValue(key);
        if (value == null || value.isBlank()) return Optional.empty();
        try { return Optional.of(root.resolve(Path.of(value)).normalize()); }
        catch (InvalidPathException invalid) { return Optional.empty(); }
    }

    private String readSettingValue(String key) throws IOException {
        return Files.isRegularFile(configuration) ? ConfigFileStore.readProperties(configuration).get(key) : null;
    }

    private void writeSettingIfUnchanged(String key, Path path, String original) throws IOException {
        synchronized (ConfigFileStore.class) {
            ensureSettingUnchanged(key, path, original);
            writeSetting(key, path);
        }
    }

    private void ensureSettingUnchanged(String key, Path path, String original) throws IOException {
        String current = readSettingValue(key);
        if (!Objects.equals(current, original) && !Objects.equals(readSetting(key).orElse(null), path)) {
            throw new IOException("The owner's newer " + key + " setting was preserved. The downloaded resource is available at " + path);
        }
    }

    private void writeSetting(String key, Path path) throws IOException {
        Path value = path.startsWith(root) ? root.relativize(path) : path;
        ConfigFileStore.writePropertyEntries(configuration, List.of(
            new ConfigFileStore.PropertyEntry(key, value.toString(), "", "", true)), "escorIA settings");
    }

    static String formatBytes(long bytes) {
        return ResourceFileTransfer.formatBytes(bytes);
    }
}
