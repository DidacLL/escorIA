package escoria.dashboard;

import escoria.protocol.SystemResources;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.zip.ZipFile;
import tools.jackson.databind.json.JsonMapper;

/**
 * Windows x64 managed ONNX CUDA runtime provisioning backed by an owner-editable catalog
 * ({@code configuration/acceleration-recommendations.json}).
 */
final class WindowsOnnxCudaSetup extends OnnxAccelerationSetup {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    record Archive(String name, String url, long bytes, String sha256, List<String> dlls) {
        Archive {
            Objects.requireNonNull(name);
            Objects.requireNonNull(url);
            dlls = dlls == null ? List.of() : List.copyOf(dlls);
        }
    }

    record BundleCatalog(String runtimeId, String minimumComputeCapability, String minimumDriverVersion,
                         long requiredDiskBytes, List<String> requiredLibraries, List<Archive> archives) {
        BundleCatalog {
            Objects.requireNonNull(runtimeId);
            requiredLibraries = requiredLibraries == null ? List.of() : List.copyOf(requiredLibraries);
            archives = archives == null ? List.of() : List.copyOf(archives);
        }
        long totalDownloadBytes() {
            return archives.stream().mapToLong(a -> Math.max(0L, a.bytes())).sum();
        }
    }

    private final Path catalogFile;
    private volatile BundleCatalog loadedCatalog;

    WindowsOnnxCudaSetup(Path root) {
        super(root);
        this.catalogFile = this.root.resolve("configuration").resolve(CATALOG_FILE);
    }

    static boolean isSupportedPlatform() {
        String architecture = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")
            && (architecture.equals("amd64") || architecture.equals("x86_64"));
    }

    BundleCatalog loadCatalog() throws IOException {
        if (Files.notExists(catalogFile)) {
            Files.createDirectories(catalogFile.getParent());
            try (InputStream template = WindowsOnnxCudaSetup.class.getResourceAsStream(CATALOG_FILE)) {
                if (template == null) throw new IOException("Missing bundled acceleration recommendations");
                Path temporary = Files.createTempFile(catalogFile.getParent(), ".acceleration-", ".tmp");
                try {
                    Files.write(temporary, template.readAllBytes(), StandardOpenOption.TRUNCATE_EXISTING);
                    try {
                        Files.move(temporary, catalogFile);
                    } catch (FileAlreadyExistsException createdByOwner) {
                        // Another action initialized the owner file.
                    }
                } finally {
                    Files.deleteIfExists(temporary);
                }
            }
        }
        try (InputStream input = Files.newInputStream(catalogFile)) {
            BundleCatalog catalog = JSON.readValue(input, BundleCatalog.class);
            loadedCatalog = catalog;
            return catalog;
        } catch (RuntimeException malformed) {
            throw new IOException("Invalid acceleration recommendations in " + catalogFile, malformed);
        }
    }

    private BundleCatalog catalogOrDefault() {
        BundleCatalog cached = loadedCatalog;
        if (cached != null) return cached;
        try {
            return loadCatalog();
        } catch (IOException ignored) {
            return null;
        }
    }

    @Override
    public boolean isRecommended(SystemResources resources) {
        if (!isSupportedPlatform() || resources == null) return false;
        BundleCatalog catalog = catalogOrDefault();
        if (catalog == null || catalog.archives().isEmpty()) return false;
        return resources.gpus().stream().anyMatch(gpu -> compatibleGpu(gpu, catalog));
    }

    @Override
    public boolean canInstallManaged(SystemResources resources) {
        if (!isSupportedPlatform()) return false;
        BundleCatalog catalog = catalogOrDefault();
        return catalog != null && !catalog.archives().isEmpty();
    }

    @Override
    public long managedDownloadBytes() {
        BundleCatalog catalog = catalogOrDefault();
        return catalog == null ? 0L : catalog.totalDownloadBytes();
    }

    @Override
    protected Optional<Path> preferredManagedDirectory() {
        BundleCatalog catalog = catalogOrDefault();
        return catalog == null ? Optional.empty() : Optional.of(managedBase.resolve(catalog.runtimeId()));
    }

    private static boolean compatibleGpu(SystemResources.Gpu gpu, BundleCatalog catalog) {
        if (gpu.vendor() != SystemResources.Gpu.Vendor.NVIDIA) return false;
        return ResourceFileTransfer.versionAtLeast(gpu.computeCapability(), catalog.minimumComputeCapability())
            && ResourceFileTransfer.versionAtLeast(gpu.driverVersion(), catalog.minimumDriverVersion());
    }

    @Override
    public Path installManaged(Consumer<String> progress, BooleanSupplier cancelled) throws IOException {
        probeExecutable();
        BundleCatalog catalog = loadCatalog();
        if (catalog.archives().isEmpty()) {
            throw new IOException("No managed GPU archives declared in " + catalogFile);
        }
        Map<String, String> original = settings();
        Files.createDirectories(managedBase);
        Optional<Path> configured = settingsDirectory(original)
            .filter(dir -> hasManagedBundleFiles(dir, catalog));
        if (configured.isPresent()) {
            progress.accept("Checking configured ONNX CUDA runtime");
            probe(configured.get(), device(original), true, cancelled);
            activate(configured.get(), original, cancelled);
            return configured.get();
        }
        Path destination = ResourceFileTransfer.safeChild(managedBase, catalog.runtimeId());
        if (hasManagedBundleFiles(destination, catalog)) {
            progress.accept("Checking existing ONNX CUDA runtime");
            // Complete bundle already present: verify directly and surface any real driver/GPU error
            // rather than silently re-downloading gigabytes on a driver mismatch.
            probe(destination, device(original), true, cancelled);
            activate(destination, original, cancelled);
            return destination;
        }
        Optional<Path> reusable = findReusableManagedBundle(catalog, destination);
        if (reusable.isPresent()) {
            progress.accept("Checking existing ONNX CUDA runtime");
            probe(reusable.get(), device(original), true, cancelled);
            activate(reusable.get(), original, cancelled);
            return reusable.get();
        }
        if (Files.exists(destination)) {
            destination = ResourceFileTransfer.safeChild(managedBase, catalog.runtimeId() + "-" + UUID.randomUUID());
        }
        if (catalog.requiredDiskBytes() > 0 && Files.getFileStore(managedBase).getUsableSpace() < catalog.requiredDiskBytes()) {
            throw new IOException("GPU runtime setup requires approximately "
                + ResourceFileTransfer.formatBytes(catalog.requiredDiskBytes()) + " of free disk space");
        }
        Path staging = Files.createTempDirectory(managedBase, "setup-");
        Path nativeFiles = Files.createDirectory(staging.resolve("native"));
        boolean published = false;
        boolean activated = false;
        Throwable primary = null;
        try (var client = ResourceFileTransfer.httpClient()) {
            for (Archive archive : catalog.archives()) {
                ResourceFileTransfer.checkCancelled(cancelled);
                Path packed = ResourceFileTransfer.safeChild(staging, archive.name());
                progress.accept("Downloading " + archive.name());
                ResourceFileTransfer.download(client, URI.create(archive.url()), packed, archive.bytes(), archive.sha256(),
                    bytes -> progress.accept("Downloading " + archive.name() + " — " + ResourceFileTransfer.formatBytes(bytes)
                        + (archive.bytes() > 0 ? " / " + ResourceFileTransfer.formatBytes(archive.bytes()) : "")), cancelled);
                progress.accept("Extracting " + archive.name());
                extractRuntimeFiles(archive, packed, nativeFiles, cancelled);
                Files.delete(packed);
            }
            if (!hasManagedBundleFiles(nativeFiles, catalog)) {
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
        } catch (Throwable failure) {
            primary = failure;
            throw failure;
        } finally {
            ResourceFileTransfer.cleanupTree(staging, primary);
            if (published && !activated) ResourceFileTransfer.cleanupTree(destination, primary);
        }
    }

    @Override
    protected void configureIsolatedEnvironment(ProcessBuilder builder, Path directory) {
        // Isolate self-contained managed bundle verification from any host developer CUDA installation on PATH.
        var environment = builder.environment();
        String windows = environment.get("SystemRoot");
        if (windows == null || windows.isBlank()) windows = "C:\\Windows";
        environment.put("PATH", directory + File.pathSeparator + Path.of(windows, "System32")
            + File.pathSeparator + windows);
    }

    private Optional<Path> findReusableManagedBundle(BundleCatalog catalog, Path primaryDestination) throws IOException {
        if (!Files.isDirectory(managedBase)) {
            return Optional.empty();
        }
        List<Path> candidates;
        try (var stream = Files.list(managedBase)) {
            candidates = stream.filter(Files::isDirectory)
                .filter(dir -> !dir.equals(primaryDestination))
                .filter(dir -> {
                    String name = dir.getFileName().toString();
                    return !name.startsWith("setup-") && !name.startsWith(".setup-")
                        && name.startsWith(catalog.runtimeId() + "-");
                })
                .sorted(java.util.Comparator.comparing(dir -> dir.getFileName().toString()))
                .toList();
        }
        for (Path candidate : candidates) {
            if (hasManagedBundleFiles(candidate, catalog)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    private static boolean hasManagedBundleFiles(Path directory, BundleCatalog catalog) {
        if (!Files.isDirectory(directory)) return false;
        if (catalog.requiredLibraries().isEmpty()) return hasCoreRuntimeFiles(directory);
        return catalog.requiredLibraries().stream().allMatch(name -> Files.isRegularFile(directory.resolve(name)));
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
                String name = entry.getName().replace('\\', '/');
                String leaf = name.substring(name.lastIndexOf('/') + 1);
                String lower = leaf.toLowerCase(Locale.ROOT);
                boolean nativeDll = javaPackage ? name.startsWith("ai/onnxruntime/native/win-x64/")
                    : name.contains("/bin/");
                nativeDll &= lower.endsWith(".dll") && (archive.dlls().isEmpty() || archive.dlls().contains(leaf));
                boolean notice = lower.startsWith("license") || lower.startsWith("thirdpartynotices");
                if (!nativeDll && !notice) continue;
                Path target = ResourceFileTransfer.safeChild(nativeDll ? destination : notices, leaf);
                StandardOpenOption[] options = nativeDll
                    ? new StandardOpenOption[]{StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE}
                    : new StandardOpenOption[]{StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE};
                try (var input = zip.getInputStream(entry);
                     var output = Files.newOutputStream(target, options)) {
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
            try (var license = WindowsOnnxCudaSetup.class.getResourceAsStream("onnx-runtime-license.txt")) {
                if (license == null) throw new IOException("Missing ONNX Runtime license notice");
                Files.copy(license, notices.resolve("LICENSE"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Files.writeString(notices.resolve("source.txt"), archive.url() + "\nSHA-256: " + archive.sha256() + "\n");
    }
}
