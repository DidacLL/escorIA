package escoria.dashboard;

import escoria.protocol.SystemResources;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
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
            if (bytes < 0) {
                throw new IllegalArgumentException("Archive size cannot be negative");
            }
            if (sha256 != null && !sha256.isBlank() && !sha256.matches("[0-9a-fA-F]{64}")) {
                throw new IllegalArgumentException("Invalid SHA-256 digest in runtime catalog");
            }
        }
    }
    record CudaCompatibility(String minimumComputeCapability, String maximumComputeCapability, String minimumDriverVersion) {
        boolean matches(SystemResources.Gpu gpu) {
            if (gpu.vendor() != SystemResources.Gpu.Vendor.NVIDIA) return false;
            if (minimumComputeCapability != null && !minimumComputeCapability.isBlank()
                && !ResourceFileTransfer.versionAtLeast(gpu.computeCapability(), minimumComputeCapability)) return false;
            if (maximumComputeCapability != null && !maximumComputeCapability.isBlank()
                && !ResourceFileTransfer.versionAtLeast(maximumComputeCapability, gpu.computeCapability())) return false;
            if (minimumDriverVersion != null && !minimumDriverVersion.isBlank()
                && !ResourceFileTransfer.versionAtLeast(gpu.driverVersion(), minimumDriverVersion)) return false;
            return true;
        }
    }

    record RuntimeOption(String id, String title, String os, String architecture, String backend,
                         CudaCompatibility cudaCompatibility, List<Archive> archives) {
        RuntimeOption {
            Objects.requireNonNull(id);
            Objects.requireNonNull(title);
            os = (os == null || os.isBlank()) ? "windows" : os.strip().toLowerCase(Locale.ROOT);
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
                Path temporary = Files.createTempFile(file.getParent(), ".llama-recommendations-", ".tmp");
                try {
                    Files.write(temporary, template.readAllBytes(), java.nio.file.StandardOpenOption.TRUNCATE_EXISTING);
                    try { Files.move(temporary, file); }
                    catch (FileAlreadyExistsException anotherSetup) { /* Another setup initialized it. */ }
                } finally {
                    Files.deleteIfExists(temporary);
                }
            }
        }
        try (InputStream input = Files.newInputStream(file)) {
            return JSON.readValue(input, Catalog.class);
        } catch (RuntimeException malformed) {
            throw new IOException("Invalid llama.cpp recommendations in " + file, malformed);
        }
    }

    static List<RuntimeOption> runtimes(Catalog catalog) {
        return runtimes(catalog, System.getProperty("os.name", ""), System.getProperty("os.arch", ""));
    }

    static List<RuntimeOption> runtimes(Catalog catalog, String osName, String osArch) {
        String currentOs = normalizeOs(osName);
        String architecture = switch (osArch == null ? "" : osArch.toLowerCase(Locale.ROOT)) {
            case "amd64", "x86_64" -> "x64";
            case "aarch64", "arm64" -> "arm64";
            default -> "";
        };
        if (currentOs.isEmpty() || architecture.isEmpty()) return List.of();
        return catalog.runtimes().stream()
            .filter(option -> currentOs.equals(normalizeOs(option.os())) && architecture.equals(option.architecture()))
            .toList();
    }

    private static String normalizeOs(String osName) {
        if (osName == null) return "";
        String lower = osName.strip().toLowerCase(Locale.ROOT);
        if (lower.startsWith("win")) return "windows";
        if (lower.contains("mac") || lower.equals("osx") || lower.equals("darwin")) return "macos";
        if (lower.contains("linux")) return "linux";
        return lower;
    }

    static RuntimeOption recommendedRuntime(List<RuntimeOption> options, SystemResources resources) {
        if (options == null || options.isEmpty()) return null;
        if (resources != null && resources.gpuObservationComplete()) {
            var cuda = options.stream()
                .filter(option -> option.cudaCompatibility() != null && "CUDA".equalsIgnoreCase(option.backend()))
                .filter(option -> resources.gpus().stream().anyMatch(option.cudaCompatibility()::matches))
                .findFirst();
            if (cuda.isPresent()) return cuda.get();
            var metal = options.stream()
                .filter(option -> "Metal".equalsIgnoreCase(option.backend()))
                .filter(option -> hasMetalEvidence(option, resources))
                .findFirst();
            if (metal.isPresent()) return metal.get();
        }
        return options.stream().filter(option -> "CPU".equalsIgnoreCase(option.backend())).findFirst()
            .orElse(options.getFirst());
    }

    private static boolean hasMetalEvidence(RuntimeOption option, SystemResources resources) {
        if (!"macos".equals(normalizeOs(option.os()))) {
            return false;
        }
        if ("macos".equals(normalizeOs(System.getProperty("os.name", "")))) {
            return true;
        }
        return resources.gpus().stream().anyMatch(gpu -> {
            String name = gpu.name();
            if (name == null) return false;
            String lower = name.toLowerCase(Locale.ROOT);
            return lower.contains("apple") || lower.contains("metal");
        });
    }

    static boolean prefersWindowsExecutableFilter() {
        return java.io.File.separatorChar == '\\';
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
        if (configured.isPresent()) return configured;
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

    Path useBinary(Path binary) throws IOException {
        return useBinary(binary, () -> false);
    }

    Path useBinary(Path binary, BooleanSupplier cancelled) throws IOException {
        String original = readSettingValue(BINARY);
        Path path = binary.toAbsolutePath().normalize();
        if (!Files.isRegularFile(path) || Files.size(path) == 0L || !Files.isExecutable(path)) {
            throw new IOException("Select an existing llama.cpp executable");
        }
        ResourceFileTransfer.checkCancelled(cancelled);
        writeSettingIfUnchanged(BINARY, path, original);
        return path;
    }

    enum VerificationStatus { UNVERIFIED, CPU_VERIFIED, GPU_OFFLOADED }

    record ModelActivation(Path model, VerificationStatus status) {
        boolean gpuOffloaded() {
            return status == VerificationStatus.GPU_OFFLOADED;
        }
    }

    Path useModel(Path model) throws IOException {
        String original = readSettingValue(MODEL);
        Path path = model.toAbsolutePath().normalize();
        verifyModel(path);
        writeSettingIfUnchanged(MODEL, path, original);
        return path;
    }

    ModelActivation useModel(Path model, Path binary, RuntimeOption runtime, Consumer<String> progress,
                             BooleanSupplier cancelled) throws IOException {
        Path path = model.toAbsolutePath().normalize();
        String originalBinary = readSettingValue(BINARY);
        String originalModel = readSettingValue(MODEL);
        verifyModel(path);
        VerificationStatus status = checkInference(runtime, binary, path, progress, cancelled);
        ResourceFileTransfer.checkCancelled(cancelled);
        writeVerifiedResources(binary, path, originalBinary, originalModel);
        return new ModelActivation(path, status);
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
        Optional<Path> configured = configuredBinary();
        if (configured.isPresent() && isCompatibleConfiguredCandidate(configured.get(), base, option.id())) {
            try {
                checkRuntime(configured.get(), option, cancelled);
                progress.accept("Reusing configured " + option.title());
                return configured.get();
            } catch (IncompatibleRuntimeException incompatible) {
                throw incompatible;
            } catch (IOException notReusable) {
                // Configured binary does not satisfy this runtime option; inspect managed directories.
            }
        }
        Path destination = ResourceFileTransfer.safeChild(base, option.id());
        if (Files.isDirectory(destination)) {
            try {
                Path reused = verifyExistingManagedDirectory(destination, option, progress, cancelled);
                if (activate) writeSettingIfUnchanged(BINARY, reused, originalSetting);
                return reused;
            } catch (IncompatibleRuntimeException incompatible) {
                throw incompatible;
            } catch (IOException damagedOrIncomplete) {
                // Preserve damaged or incomplete canonical directory; check alternatives or install fresh.
            }
        }
        Optional<Path> sibling = findReusableRuntime(base, option, progress, cancelled);
        if (sibling.isPresent()) {
            if (activate) writeSettingIfUnchanged(BINARY, sibling.get(), originalSetting);
            return sibling.get();
        }
        Path target = Files.exists(destination)
            ? ResourceFileTransfer.safeChild(base, option.id() + "-" + UUID.randomUUID())
            : destination;
        Path staging = Files.createTempDirectory(base, "setup-");
        Path unpacked = Files.createDirectory(staging.resolve("runtime"));
        boolean published = false;
        boolean activated = false;
        Throwable primary = null;
        try (var client = ResourceFileTransfer.httpClient()) {
            for (Archive archive : option.archives()) {
                ResourceFileTransfer.checkCancelled(cancelled);
                Path downloaded = ResourceFileTransfer.safeChild(staging, archive.name());
                progress.accept("Downloading " + archive.name());
                ResourceFileTransfer.download(client, URI.create(archive.url()), downloaded, archive.bytes(), archive.sha256(),
                    bytes -> progress.accept("Downloading " + archive.name() + " — " + ResourceFileTransfer.formatBytes(bytes)
                        + (archive.bytes() > 0 ? " / " + ResourceFileTransfer.formatBytes(archive.bytes()) : "")), cancelled);
                progress.accept("Extracting " + archive.name());
                ResourceFileTransfer.extractZip(downloaded, unpacked, bytes -> {}, cancelled);
                Files.delete(downloaded);
            }
            Path executable = findUnified(unpacked).orElseThrow(() -> new IOException("The selected release does not contain a llama executable"));
            if (java.io.File.separatorChar != '\\') {
                executable.toFile().setExecutable(true, false);
            }
            progress.accept("Checking " + option.title() + " compatibility");
            checkRuntime(executable, option, cancelled);
            Path relative = unpacked.relativize(executable);
            try {
                ResourceFileTransfer.moveDirectory(unpacked, target);
            } catch (FileAlreadyExistsException alreadyPresent) {
                target = ResourceFileTransfer.safeChild(base, option.id() + "-" + UUID.randomUUID());
                ResourceFileTransfer.moveDirectory(unpacked, target);
            }
            published = true;
            ResourceFileTransfer.checkCancelled(cancelled);
            Path installed = target.resolve(relative);
            if (activate) {
                writeSettingIfUnchanged(BINARY, installed, originalSetting);
                activated = true;
            }
            return installed;
        } catch (Throwable failure) {
            primary = failure;
            throw failure;
        } finally {
            ResourceFileTransfer.cleanupTree(staging, primary);
            if (published && activate && !activated) ResourceFileTransfer.cleanupTree(target, primary);
        }
    }

    static boolean isCompatibleConfiguredCandidate(Path configured, Path managedBase, String optionId) {
        String executableName = configured.getFileName() == null ? "" : configured.getFileName().toString();
        if (!executableName.equalsIgnoreCase("llama.exe") && !executableName.equals("llama")) {
            return false;
        }
        if (!configured.startsWith(managedBase)) {
            return false;
        }
        Path rel = managedBase.relativize(configured);
        if (rel.getNameCount() == 0) return false;
        String dirName = rel.getName(0).toString();
        return !isStagingName(dirName) && (dirName.equals(optionId) || dirName.startsWith(optionId + "-"));
    }

    private Path verifyExistingManagedDirectory(Path directory, RuntimeOption option, Consumer<String> progress,
                                                BooleanSupplier cancelled) throws IOException {
        if (!Files.isDirectory(directory)) {
            throw new IOException("Damaged installation at " + directory.getFileName() + ": expected a directory.");
        }
        try (var entries = Files.list(directory)) {
            if (entries.anyMatch(path -> isStagingName(path.getFileName().toString()))) {
                throw new IOException("Incomplete installation in " + directory.getFileName()
                    + ": unfinished staging files present.");
            }
        }
        Optional<Path> existing = findUnified(directory);
        if (existing.isEmpty()) {
            throw new IOException("Incomplete installation in " + directory.getFileName()
                + ": missing llama executable.");
        }
        if (Files.size(existing.get()) == 0L) {
            throw new IOException("Damaged installation in " + directory.getFileName()
                + ": llama executable is empty (0 bytes).");
        }
        progress.accept("Checking existing " + option.title());
        checkRuntime(existing.get(), option, cancelled);
        return existing.get();
    }

    private Optional<Path> findReusableRuntime(Path base, RuntimeOption option, Consumer<String> progress,
                                               BooleanSupplier cancelled) throws IOException {
        List<Path> candidates;
        try (var stream = Files.list(base)) {
            candidates = stream.filter(Files::isDirectory)
                .filter(dir -> {
                    String name = dir.getFileName().toString();
                    return !isStagingName(name) && name.startsWith(option.id() + "-");
                })
                .sorted(Comparator.comparing(dir -> dir.getFileName().toString()))
                .toList();
        }
        for (Path candidate : candidates) {
            ResourceFileTransfer.checkCancelled(cancelled);
            try {
                return Optional.of(verifyExistingManagedDirectory(candidate, option, progress, cancelled));
            } catch (IncompatibleRuntimeException incompatible) {
                throw incompatible;
            } catch (IOException ignored) {
                // Continue scanning other completed runtime copies.
            }
        }
        return Optional.empty();
    }

    private static boolean isStagingName(String name) {
        return name.startsWith("setup-") || name.startsWith(".setup-");
    }

    private static Optional<Path> findUnified(Path base) throws IOException {
        var found = new ArrayList<Path>();
        Files.walkFileTree(base, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(base) && isStagingName(dir.getFileName().toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path path, BasicFileAttributes attrs) {
                if (attrs.isRegularFile()) {
                    String name = path.getFileName().toString();
                    if (name.equalsIgnoreCase("llama.exe") || name.equals("llama")) {
                        found.add(path);
                        return FileVisitResult.TERMINATE;
                    }
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return found.isEmpty() ? Optional.empty() : Optional.of(found.getFirst());
    }

    private static final class IncompatibleRuntimeException extends IOException {
        IncompatibleRuntimeException(String message) {
            super(message);
        }
    }

    private void checkRuntime(Path binary, RuntimeOption option, BooleanSupplier cancelled) throws IOException {
        String version;
        try {
            version = runRuntimeCommand(binary, List.of("--version"), cancelled);
        } catch (IOException failure) {
            throw new IOException("Damaged runtime (" + binary.getFileName() + "): " + failure.getMessage(), failure);
        }
        if (!version.toLowerCase(Locale.ROOT).contains("version:")) {
            throw new IOException("Damaged runtime (" + binary.getFileName()
                + "): did not report a valid llama.cpp version.");
        }
        if (!"CPU".equalsIgnoreCase(option.backend())) {
            String devices;
            try {
                devices = runRuntimeCommand(binary, List.of("cli", "--list-devices"), cancelled);
            } catch (IOException failure) {
                throw new IOException("Damaged or incompatible runtime (" + binary.getFileName()
                    + "): " + failure.getMessage(), failure);
            }
            String pattern = devicePattern(option.backend());
            if (!devices.lines().anyMatch(line -> line.strip().matches(pattern))) {
                throw new IncompatibleRuntimeException(
                    "Incompatible runtime: the selected llama.cpp release could not access a compatible "
                        + option.backend() + " device");
            }
        }
    }

    private static String devicePattern(String backend) {
        String lower = backend == null ? "" : backend.strip().toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "metal" -> "(?i)(?:MTL|Metal)\\d+: .*";
            case "rocm", "hip" -> "(?i)(?:HIP|ROCm)\\d+: .*";
            default -> "(?i)" + java.util.regex.Pattern.quote(backend.strip()) + "\\d+: .*";
        };
    }

    /**
     * Verifies a short 1-token completion for managed catalog runtimes whose CLI contract is known.
     * Arbitrary non-managed binaries ({@code option == null}) are not subjected to CLI flag assumptions.
     */
    VerificationStatus checkInference(RuntimeOption option, Path binary, Path model, Consumer<String> progress,
                                      BooleanSupplier cancelled) throws IOException {
        if (option == null) {
            return VerificationStatus.UNVERIFIED;
        }
        progress.accept("Checking the model with " + option.title());
        boolean legacyCli = binary.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("llama-cli");
        boolean gpuBackend = !"CPU".equalsIgnoreCase(option.backend());
        var arguments = new ArrayList<String>();
        if (!legacyCli) arguments.add("completion");
        arguments.addAll(List.of("-m", model.toString(), "-p", "Hello", "-c", "512", "-n", "1", "--no-warmup", "-no-cnv", "--verbose"));
        if (gpuBackend) {
            arguments.addAll(List.of("-ngl", "auto"));
        }
        String output = runRuntimeCommand(binary, arguments, cancelled);
        if (gpuBackend && output.matches("(?s).*offloaded [1-9]\\d*/\\d+ layers to GPU.*")) {
            return VerificationStatus.GPU_OFFLOADED;
        }
        return VerificationStatus.CPU_VERIFIED;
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
        Path executable = binary.toAbsolutePath().normalize();
        if (!Files.isRegularFile(executable)) throw new IOException("Select or install llama.cpp first");
        if (executable.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("llama-cli")) {
            throw new IOException("This installation uses the older llama-cli executable. Install a release with the llama download command, or reuse a local GGUF.");
        }
        var arguments = new ArrayList<>(List.of(executable.toString(), "download", "-hf", repository.strip(), "--no-mmproj"));
        if (file != null && !file.isBlank()) { arguments.add("--hf-file"); arguments.add(file); }
        Process process = null;
        var lastError = new AtomicReference<>("");
        var lastActivity = new java.util.concurrent.atomic.AtomicLong(System.nanoTime());
        Thread stderrReader = null;
        try {
            progress.accept("Downloading with llama.cpp — " + repository);
            var builder = new ProcessBuilder(arguments).directory(executable.getParent().toFile());
            configureManagedPath(builder, executable);
            process = builder.start();
            activeProcess.set(process);
            ResourceFileTransfer.checkCancelled(cancelled);
            Process started = process;
            stderrReader = Thread.ofPlatform().daemon().name("llama-download-stderr").start(() -> {
                try (var err = new BufferedReader(new InputStreamReader(started.getErrorStream(),
                    StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(java.nio.charset.CodingErrorAction.REPLACE)
                        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPLACE)))) {
                    String line;
                    while ((line = err.readLine()) != null) {
                        lastActivity.set(System.nanoTime());
                        String trimmed = line.strip();
                        if (!trimmed.isEmpty()) lastError.set(trimmed);
                    }
                } catch (IOException ignored) {
                    // Process exited or cancelled.
                }
            });
            var stdoutResult = new AtomicReference<String>();
            Thread stdoutReader = Thread.ofPlatform().daemon().name("llama-download-stdout").start(() -> {
                try (var out = new BufferedReader(new InputStreamReader(started.getInputStream(),
                    StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(java.nio.charset.CodingErrorAction.REPLACE)
                        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPLACE)))) {
                    String line;
                    while ((line = out.readLine()) != null) {
                        lastActivity.set(System.nanoTime());
                        if (!line.isBlank()) stdoutResult.set(line.strip());
                    }
                } catch (IOException ignored) {
                    // Process exited or cancelled.
                }
            });
            long idleLimitNanos = java.util.concurrent.TimeUnit.MINUTES.toNanos(5);
            while (!process.waitFor(200, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                ResourceFileTransfer.checkCancelled(cancelled);
                if (System.nanoTime() - lastActivity.get() > idleLimitNanos) {
                    throw new IOException("llama.cpp download stalled without output");
                }
            }
            stdoutReader.join(2000);
            stderrReader.join(2000);
            ResourceFileTransfer.checkCancelled(cancelled);
            String result = stdoutResult.get();
            if (process.exitValue() != 0 || result == null) {
                String error = lastError.get();
                throw new IOException("llama.cpp did not complete the download" + (error.isBlank() ? "" : ": " + error));
            }
            ResourceFileTransfer.checkCancelled(cancelled);
            Path model;
            try {
                model = Path.of(result).toAbsolutePath().normalize();
            } catch (InvalidPathException invalid) {
                throw new IOException("llama.cpp returned an invalid model path: " + result, invalid);
            }
            verifyModel(model);
            VerificationStatus status = checkInference(verification, executable, model, progress, cancelled);
            ResourceFileTransfer.checkCancelled(cancelled);
            if (verification == null) writeSettingIfUnchanged(MODEL, model, originalSetting);
            else writeVerifiedResources(executable, model, originalBinary, originalSetting);
            return new ModelActivation(model, status);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CancellationException("Model download cancelled");
        } finally {
            if (process != null) {
                activeProcess.compareAndSet(process, null);
                ResourceFileTransfer.destroyProcessTree(process);
            }
        }
    }

    /** A managed runtime must find its own native libraries independently of installed toolkits. */
    private void configureManagedPath(ProcessBuilder builder, Path binary) {
        if (!binary.startsWith(root.resolve("tools").resolve("llama.cpp"))) return;
        Path dir = binary.getParent();
        if (dir == null) return;
        if (java.io.File.separatorChar == '\\') {
            String systemRoot = builder.environment().get("SystemRoot");
            if (systemRoot == null || systemRoot.isBlank()) return;
            builder.environment().put("PATH", dir + java.io.File.pathSeparator
                + Path.of(systemRoot, "System32") + java.io.File.pathSeparator + systemRoot);
        } else {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            String varName = os.contains("mac") ? "DYLD_LIBRARY_PATH" : "LD_LIBRARY_PATH";
            String existing = builder.environment().get(varName);
            builder.environment().put(varName, existing == null || existing.isBlank()
                ? dir.toString() : dir + java.io.File.pathSeparator + existing);
        }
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
        ResourceFileTransfer.destroyProcessTree(activeProcess.get());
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
