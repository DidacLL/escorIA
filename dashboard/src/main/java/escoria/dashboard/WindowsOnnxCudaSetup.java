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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
    private static final String CHECKSUMS_FILE = "checksums.sha256";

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
        Path destination = ResourceFileTransfer.safeChild(managedBase, catalog.runtimeId());
        var candidates = new LinkedHashSet<Path>();
        settingsDirectory(original).ifPresent(candidates::add);
        candidates.add(destination);
        candidates.addAll(alternativeManagedDirectories(catalog, destination));

        Path verifiedCandidate = null;
        for (Path candidate : candidates) {
            ResourceFileTransfer.checkCancelled(cancelled);
            if (!hasManagedBundleFiles(candidate, catalog)) {
                continue;
            }
            Boolean checksumStatus = checkBundleChecksums(candidate, catalog, cancelled);
            if (Boolean.FALSE.equals(checksumStatus)) {
                // Missing required coverage or checksum mismatch: damaged bundle; continue recovery.
                continue;
            }
            progress.accept("Checking existing ONNX CUDA runtime");
            try {
                probe(candidate, device(original), true, cancelled);
                verifiedCandidate = candidate;
                break;
            } catch (IOException probeFailure) {
                if (Boolean.TRUE.equals(checksumStatus)) {
                    // All required libraries are cryptographically intact: surface driver/GPU
                    // incompatibility directly rather than silently re-downloading gigabytes.
                    throw probeFailure;
                }
                // Unverified directory failed probing (possibly corrupted DLLs); try remaining
                // candidates or install fresh without overwriting existing files.
            }
        }
        if (verifiedCandidate != null) {
            activate(verifiedCandidate, original, cancelled);
            return verifiedCandidate;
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
        var extractedChecksums = new LinkedHashMap<String, String>();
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
                extractRuntimeFiles(archive, packed, nativeFiles, extractedChecksums, cancelled);
                Files.delete(packed);
            }
            if (!hasManagedBundleFiles(nativeFiles, catalog)) {
                throw new IOException("Managed ONNX CUDA bundle is incomplete after extraction");
            }
            writeBundleChecksums(nativeFiles, extractedChecksums);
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

    private List<Path> alternativeManagedDirectories(BundleCatalog catalog, Path primaryDestination) throws IOException {
        if (!Files.isDirectory(managedBase)) {
            return List.of();
        }
        try (var stream = Files.list(managedBase)) {
            return stream.filter(Files::isDirectory)
                .filter(dir -> !dir.equals(primaryDestination))
                .filter(dir -> {
                    String name = dir.getFileName().toString();
                    return !name.startsWith("setup-") && !name.startsWith(".setup-")
                        && name.startsWith(catalog.runtimeId() + "-");
                })
                .sorted(java.util.Comparator.comparing(dir -> dir.getFileName().toString()))
                .toList();
        }
    }

    /**
     * Returns {@code Boolean.TRUE} when recorded checksums cover every required library and match
     * all listed files, {@code Boolean.FALSE} when the manifest is incomplete, malformed, or any
     * file is damaged, or {@code null} when no checksum manifest is present.
     */
    static Boolean checkBundleChecksums(Path directory, BundleCatalog catalog, BooleanSupplier cancelled) throws IOException {
        Path manifest = directory.resolve(CHECKSUMS_FILE);
        if (!Files.isRegularFile(manifest)) {
            return null;
        }
        var recorded = new LinkedHashMap<String, String>();
        for (String line : Files.readAllLines(manifest)) {
            String trimmed = line.strip();
            if (trimmed.isEmpty()) continue;
            int sep = trimmed.indexOf('=');
            if (sep <= 0 || sep >= trimmed.length() - 1) {
                return Boolean.FALSE;
            }
            recorded.put(trimmed.substring(0, sep).strip(), trimmed.substring(sep + 1).strip());
        }
        List<String> required = (catalog != null && !catalog.requiredLibraries().isEmpty())
            ? catalog.requiredLibraries()
            : List.of(System.mapLibraryName("onnxruntime"), System.mapLibraryName("onnxruntime4j_jni"));
        for (String requiredLibrary : required) {
            if (!recorded.containsKey(requiredLibrary)) {
                return Boolean.FALSE;
            }
        }
        for (var entry : recorded.entrySet()) {
            try {
                Path file = ResourceFileTransfer.safeChild(directory, entry.getKey());
                ResourceFileTransfer.verifyFile(file, 0L, entry.getValue(), cancelled);
            } catch (IOException damaged) {
                return Boolean.FALSE;
            }
        }
        return recorded.isEmpty() ? Boolean.FALSE : Boolean.TRUE;
    }

    private static void writeBundleChecksums(Path directory, Map<String, String> checksums) throws IOException {
        var lines = new ArrayList<String>(checksums.size());
        for (var entry : checksums.entrySet()) {
            lines.add(entry.getKey() + "=" + entry.getValue());
        }
        Files.write(directory.resolve(CHECKSUMS_FILE), lines,
            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
    }

    private static boolean hasManagedBundleFiles(Path directory, BundleCatalog catalog) {
        if (!Files.isDirectory(directory)) return false;
        if (catalog.requiredLibraries().isEmpty()) return hasCoreRuntimeFiles(directory);
        return catalog.requiredLibraries().stream().allMatch(name -> {
            Path file = directory.resolve(name);
            try {
                return Files.isRegularFile(file) && Files.size(file) > 0L;
            } catch (IOException unreadable) {
                return false;
            }
        });
    }

    /** Keep native binaries and notices only. The GPU Java binding is the same API as Core's existing binding. */
    private static void extractRuntimeFiles(Archive archive, Path packed, Path destination,
                                            Map<String, String> checksums,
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
                MessageDigest digest = nativeDll ? sha256Digest() : null;
                try (var input = zip.getInputStream(entry);
                     var output = Files.newOutputStream(target, options)) {
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        ResourceFileTransfer.checkCancelled(cancelled);
                        output.write(buffer, 0, count);
                        if (digest != null) digest.update(buffer, 0, count);
                    }
                }
                if (nativeDll) {
                    checksums.put(leaf, HexFormat.of().formatHex(digest.digest()));
                    extracted++;
                }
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

    private static MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError("SHA-256 unavailable", impossible);
        }
    }
}
