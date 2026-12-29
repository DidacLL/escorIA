package escoria.dashboard;

import escoria.protocol.SystemResources;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Provisions the explicitly selected non-LLM resources in the owner's application root. */
final class ResourceSetupBackend {
    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final String CATALOG_RESOURCE = "/escoria/dashboard/resource-recommendations.json";
    static final String CATALOG_FILE = "resource-recommendations.json";

    enum Capability {
        EMBEDDING("Text embeddings"),
        NLI("Evidence evaluation"),
        QUESTION_ANSWERING("Question answering"),
        OCR("Optical character recognition"),
        SPEECH("Speech recognition");

        private final String title;
        Capability(String title) { this.title = title; }
        String title() { return title; }
    }

    enum Action { SKIP, DOWNLOAD, USE_LOCAL }

    record LocalField(String key, String label, boolean directory, boolean required) {}

    record Recommendation(String id, String title, String description, String sourceUrl, String license,
                          long downloadBytes, long diskBytes, long minimumMemoryBytes) {}

    record CapabilityOptions(Capability capability, List<Recommendation> recommendations, String suggestedId,
                             List<LocalField> localFields, Map<String, String> configuredValues,
                             boolean configured, String validationMessage) {
        CapabilityOptions(Capability capability, List<Recommendation> recommendations, String suggestedId,
                          List<LocalField> localFields, Map<String, String> configuredValues,
                          boolean configured) {
            this(capability, recommendations, suggestedId, localFields, configuredValues, configured, "");
        }
    }

    record Selection(Capability capability, Action action, String recommendationId, Map<String, Path> localPaths,
                     Map<String, String> parameters) {
        Selection {
            Objects.requireNonNull(capability);
            Objects.requireNonNull(action);
            localPaths = localPaths == null ? Map.of() : Map.copyOf(localPaths);
            parameters = parameters == null ? Map.of() : Map.copyOf(parameters);
        }

        Selection(Capability capability, Action action, String recommendationId, Map<String, Path> localPaths) {
            this(capability, action, recommendationId, localPaths, Map.of());
        }
    }

    record Progress(Capability capability, String message, long completedBytes, long totalBytes) {}
    record Outcome(Capability capability, boolean success, String message) {}

    private record Catalog(List<CatalogEntry> recommendations) {}

    private record CatalogEntry(Capability capability, String id, String title, String description,
                                String sourceUrl, String license, long downloadBytes, long diskBytes,
                                long minimumMemoryBytes, int priority, List<String> architectures,
                                long cudaMinimumMemoryBytes, int cudaPriority,
                                List<ResourceFile> files, Map<String, String> settings) {
        Recommendation publicChoice() {
            return new Recommendation(id, title, description == null ? "" : description, sourceUrl, license,
                downloadBytes, diskBytes, minimumMemoryBytes);
        }
    }

    private record ResourceFile(String url, String path, long size, String sha256, boolean archive) {}
    private record SettingPatch(Map<String, String> setValues, Set<String> clearKeys) {}

    private final Path root;
    private final Path settingsFile;
    private final Path catalogFile;
    private final Path resources;
    // Keep the choices shown to the owner together with their exact download declarations.
    // Changes to the editable catalog appear when setup options are opened again.
    private volatile List<CatalogEntry> shownCatalog;

    ResourceSetupBackend(Path root) {
        this.root = root.toAbsolutePath().normalize();
        settingsFile = this.root.resolve("configuration").resolve("escoria.properties");
        catalogFile = this.root.resolve("configuration").resolve(CATALOG_FILE);
        resources = this.root.resolve("resources");
    }

    /** Reads current settings and recommendations without contacting any model publisher. */
    List<CapabilityOptions> options(SystemResources resourcesSnapshot) throws IOException {
        return options(resourcesSnapshot, false);
    }

    List<CapabilityOptions> options(SystemResources resourcesSnapshot, boolean cudaRecommended) throws IOException {
        List<CatalogEntry> catalog = readCatalog();
        shownCatalog = catalog;
        Map<String, String> values = readSettings();
        var result = new ArrayList<CapabilityOptions>();
        for (Capability capability : Capability.values()) {
            List<CatalogEntry> candidates = catalog.stream()
                .filter(entry -> entry.capability() == capability && supportsArchitecture(entry))
                .toList();
            var fields = localFields(capability);
            var configured = new LinkedHashMap<String, String>();
            for (LocalField field : fields) {
                configured.put(field.key(), values.getOrDefault(field.key(), ""));
            }
            boolean usable;
            String validationMessage = "";
            try {
                validate(capability, values);
                usable = true;
            } catch (IOException | RuntimeException invalid) {
                usable = false;
                validationMessage = invalid.getMessage() == null ? invalid.toString() : invalid.getMessage();
            }
            var suggestion = suggest(candidates, resourcesSnapshot, cudaRecommended);
            result.add(new CapabilityOptions(capability,
                candidates.stream().map(CatalogEntry::publicChoice).toList(),
                suggestion == null ? null : suggestion.id(),
                fields, Map.copyOf(configured), usable, validationMessage));
        }
        return List.copyOf(result);
    }

    /** Explicit setup action. Each capability is independently validated and activated. */
    synchronized List<Outcome> provision(List<Selection> selections, Consumer<Progress> progress,
                                         BooleanSupplier cancelled) {
        Objects.requireNonNull(progress);
        Objects.requireNonNull(cancelled);
        var outcomes = new ArrayList<Outcome>();
        List<CatalogEntry> catalog = shownCatalog;
        boolean stopped = false;
        for (Selection selection : selections) {
            var capability = selection.capability();
            if (selection.action() == Action.SKIP) {
                outcomes.add(new Outcome(capability, true, "Skipped."));
                continue;
            }
            if (stopped || cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) {
                outcomes.add(new Outcome(capability, false, "Cancelled."));
                stopped = true;
                continue;
            }
            try {
                var before = readSettings();
                SettingPatch patch;
                String message;
                if (selection.action() == Action.DOWNLOAD) {
                    if (catalog == null) {
                        catalog = readCatalog();
                    }
                    CatalogEntry entry = findRecommendation(catalog, selection);
                    CatalogEntry previousEntry = findConfiguredRecommendation(catalog, capability, before).orElse(null);
                    Path installed = install(entry, progress, cancelled, before);
                    Map<String, String> setValues = installSettings(entry, installed, true);
                    Set<String> clearKeys = new LinkedHashSet<>();
                    if (previousEntry != null && !previousEntry.id().equals(entry.id())) {
                        for (String key : modelParameterKeys(capability)) {
                            if (!entry.settings().containsKey(key)
                                    && previousEntry.settings().containsKey(key)
                                    && Objects.equals(before.get(key), previousEntry.settings().get(key))) {
                                clearKeys.add(key);
                            }
                        }
                    }
                    patch = new SettingPatch(setValues, Set.copyOf(clearKeys));
                    message = "Installed " + entry.title() + ".";
                } else {
                    if (catalog == null) {
                        try {
                            catalog = readCatalog();
                        } catch (IOException unreadable) {
                            catalog = List.of();
                        }
                    }
                    patch = localSettings(selection, before, catalog);
                    message = patch.clearKeys().isEmpty()
                        ? "Using existing local resources."
                        : "Using existing local resources; predecessor model settings were cleared.";
                }
                ResourceFileTransfer.checkCancelled(cancelled);
                var effective = new LinkedHashMap<>(before);
                effective.keySet().removeAll(patch.clearKeys());
                effective.putAll(patch.setValues());
                validate(capability, effective);
                ResourceFileTransfer.checkCancelled(cancelled);
                activate(capability, before, patch.setValues(), patch.clearKeys());
                outcomes.add(new Outcome(capability, true, message));
            } catch (CancellationException interrupted) {
                stopped = true;
                outcomes.add(new Outcome(capability, false, "Cancelled."));
            } catch (IOException | RuntimeException failure) {
                String message = failure.getMessage();
                outcomes.add(new Outcome(capability, false,
                    message == null || message.isBlank() ? failure.toString() : message));
            }
        }
        return List.copyOf(outcomes);
    }

    private List<CatalogEntry> readCatalog() throws IOException {
        if (Files.notExists(catalogFile)) {
            Files.createDirectories(catalogFile.getParent());
            try (var template = ResourceSetupBackend.class.getResourceAsStream(CATALOG_RESOURCE)) {
                if (template == null) {
                    throw new IOException("Missing bundled resource recommendations");
                }
                Path temporary = Files.createTempFile(catalogFile.getParent(), ".recommendations-", ".tmp");
                try {
                    Files.write(temporary, template.readAllBytes(), StandardOpenOption.TRUNCATE_EXISTING);
                    try {
                        Files.move(temporary, catalogFile);
                    } catch (FileAlreadyExistsException createdByOwner) {
                        // Another configuration action initialized the owner file.
                    }
                } finally {
                    Files.deleteIfExists(temporary);
                }
            }
        }
        final Catalog catalog;
        try (var input = Files.newInputStream(catalogFile)) {
            catalog = JSON.readValue(input, Catalog.class);
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid resource recommendations in " + catalogFile, invalid);
        }
        if (catalog == null || catalog.recommendations() == null) {
            throw new IOException("Resource recommendations are missing in " + catalogFile);
        }
        var identifiers = new HashSet<String>();
        for (CatalogEntry entry : catalog.recommendations()) {
            validateCatalogEntry(entry);
            if (!identifiers.add(entry.capability() + ":" + entry.id())) {
                throw new IOException("Duplicate resource recommendation: " + entry.id());
            }
        }
        return List.copyOf(catalog.recommendations());
    }

    private void validateCatalogEntry(CatalogEntry entry) throws IOException {
        if (entry == null || entry.capability() == null || entry.id() == null
                || !entry.id().matches("[A-Za-z0-9][A-Za-z0-9._-]*")
                || entry.title() == null || entry.title().isBlank()
                || entry.sourceUrl() == null || entry.sourceUrl().isBlank()
                || entry.license() == null || entry.license().isBlank()
                || entry.downloadBytes() < 0 || entry.diskBytes() < 0 || entry.minimumMemoryBytes() < 0
                || entry.cudaMinimumMemoryBytes() < 0 || entry.cudaPriority() < 0
                || entry.files() == null || entry.files().isEmpty() || entry.settings() == null) {
            throw new IOException("Invalid resource recommendation in " + catalogFile);
        }
        Path base = resources.toAbsolutePath().normalize();
        for (ResourceFile file : entry.files()) {
            if (file == null || file.url() == null || file.path() == null || file.size() < 0
                    || (file.sha256() != null && !file.sha256().isBlank()
                        && !file.sha256().matches("[0-9a-fA-F]{64}"))) {
                throw new IOException("Invalid download file in recommendation " + entry.id());
            }
            URI uri;
            try {
                uri = URI.create(file.url());
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Invalid download URL in recommendation " + entry.id(), invalid);
            }
            if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null) {
                throw new IOException("Resource recommendations require HTTP(S) download URLs: " + entry.id());
            }
            Path target = ResourceFileTransfer.safeChild(base, file.path());
            if (!file.archive() && target.equals(base)) {
                throw new IOException("Missing download filename in recommendation " + entry.id());
            }
        }
        for (String key : entry.settings().keySet()) {
            if (key == null || key.isBlank() || entry.settings().get(key) == null) {
                throw new IOException("Invalid setting " + key + " for recommendation " + entry.id());
            }
        }
        for (LocalField field : localFields(entry.capability())) {
            String path = entry.settings().get(field.key());
            if (field.required() && (path == null || path.isBlank())) {
                throw new IOException("Missing resource path " + field.key() + " in " + entry.id());
            }
            if (path != null && !path.isBlank()) {
                ResourceFileTransfer.safeChild(base, path);
            }
        }
    }

    private static CatalogEntry findRecommendation(List<CatalogEntry> catalog, Selection selection) throws IOException {
        return catalog.stream()
            .filter(entry -> entry.capability() == selection.capability()
                && entry.id().equals(selection.recommendationId()) && supportsArchitecture(entry))
            .findFirst().orElseThrow(() -> new IOException("The selected recommendation is unavailable."));
    }

    private static boolean supportsArchitecture(CatalogEntry entry) {
        if (entry.architectures() == null || entry.architectures().isEmpty()) {
            return true;
        }
        String architecture = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        return entry.architectures().stream().anyMatch(value -> value.equalsIgnoreCase(architecture));
    }

    private static CatalogEntry suggest(List<CatalogEntry> choices, SystemResources snapshot, boolean cudaRecommended) {
        Long totalMemory = snapshot == null || snapshot.installed() == null
            ? null : snapshot.installed().memoryBytes();
        Long freeMemory = snapshot == null || snapshot.available() == null
            ? null : snapshot.available().freeMemoryBytes();
        Long freeDisk = snapshot == null || snapshot.available() == null || snapshot.available().disk() == null
            ? null : snapshot.available().disk().usableBytes();

        var fitting = choices.stream().filter(entry -> entry.priority() > 0)
            .filter(entry -> totalMemory == null || totalMemory >= entry.minimumMemoryBytes())
            .filter(entry -> freeMemory == null || freeMemory >= entry.minimumMemoryBytes())
            .filter(entry -> freeDisk == null || freeDisk >= peakDiskBytes(entry))
            .toList();
        if (cudaRecommended && snapshot != null) {
            // CUDA device order is independent of the OS inventory. Use a conservative
            // estimate when several NVIDIA devices are available rather than adding their VRAM.
            var availableVram = snapshot.gpus().stream()
                .filter(gpu -> gpu.vendor() == SystemResources.Gpu.Vendor.NVIDIA)
                .map(SystemResources.Gpu::freeMemoryBytes).filter(Objects::nonNull)
                .mapToLong(Long::longValue).min();
            if (availableVram.isPresent()) {
                var gpuChoice = fitting.stream().filter(entry -> entry.cudaPriority() > 0)
                    .filter(entry -> entry.cudaMinimumMemoryBytes() <= availableVram.getAsLong())
                    .max(Comparator.comparingInt(CatalogEntry::cudaPriority));
                if (gpuChoice.isPresent()) return gpuChoice.get();
                if (choices.stream().anyMatch(entry -> entry.cudaPriority() > 0)) {
                    // A smaller model is the suggested alternative when device memory is limited.
                    return fitting.stream().min(Comparator.comparingLong(CatalogEntry::downloadBytes)).orElse(null);
                }
            }
        }
        if (totalMemory == null || freeMemory == null || freeDisk == null) {
            return fitting.stream().min(Comparator.comparingLong(CatalogEntry::downloadBytes)).orElse(null);
        }
        return fitting.stream().max(Comparator.comparingInt(CatalogEntry::priority)).orElse(null);
    }

    private static long peakDiskBytes(CatalogEntry entry) {
        long packed = entry.files().stream().filter(ResourceFile::archive)
            .mapToLong(ResourceFile::size).max().orElse(0);
        long expanded = entry.diskBytes() > Long.MAX_VALUE - packed
            ? Long.MAX_VALUE : entry.diskBytes() + packed;
        return Math.max(entry.downloadBytes(), expanded);
    }

    private Path install(CatalogEntry entry, Consumer<Progress> progress, BooleanSupplier cancelled,
                         Map<String, String> currentSettings) throws IOException {
        var capability = entry.capability();
        Optional<Path> configured = resolveConfiguredDirectory(entry, currentSettings);
        if (configured.isPresent()) {
            try {
                validateInstalled(entry, configured.get(), cancelled);
                progress.accept(new Progress(capability, "Reusing configured local files.", 1, 1));
                return configured.get();
            } catch (IOException notMatching) {
                // Configured path points to a different or incomplete resource; check managed installations.
            }
        }
        Path parent = resources.resolve(capability.name().toLowerCase(Locale.ROOT));
        Files.createDirectories(parent);
        Path target = parent.resolve(entry.id() + "-" + fingerprint(entry.files()));
        if (Files.isDirectory(target)) {
            try {
                validateInstalled(entry, target, cancelled);
                progress.accept(new Progress(capability, "Reusing verified local files.", 1, 1));
                return target;
            } catch (IOException damagedOrIncomplete) {
                // Preserve damaged or incomplete canonical directory; check alternatives or install fresh.
            }
        }
        Optional<Path> reusable = findReusableInstallation(entry, parent, target, cancelled);
        if (reusable.isPresent()) {
            progress.accept(new Progress(capability, "Reusing verified local files.", 1, 1));
            return reusable.get();
        }

        long free = Files.getFileStore(parent).getUsableSpace();
        if (entry.diskBytes() > 0 && free < peakDiskBytes(entry)) {
            throw new IOException("Insufficient free space for " + entry.title());
        }
        Path staging = Files.createTempDirectory(parent, ".setup-");
        try {
            long downloaded = 0;
            try (var client = ResourceFileTransfer.httpClient()) {
                for (ResourceFile file : entry.files()) {
                    ResourceFileTransfer.checkCancelled(cancelled);
                    Path destination = ResourceFileTransfer.safeChild(staging, file.path());
                    long previous = downloaded;
                    if (file.archive()) {
                        Path packed = staging.resolve("download-" + UUID.randomUUID() + ".zip");
                        ResourceFileTransfer.download(client, URI.create(file.url()), packed, file.size(),
                            file.sha256(), bytes -> progress.accept(new Progress(capability, "Downloading " + entry.title(),
                                previous + bytes, entry.downloadBytes())), cancelled);
                        downloaded += Files.size(packed);
                        progress.accept(new Progress(capability, "Extracting " + entry.title(), 0, entry.diskBytes()));
                        ResourceFileTransfer.extractZip(packed, destination, throttledExtraction(
                            capability, entry, progress), cancelled);
                        Files.delete(packed);
                    } else {
                        ResourceFileTransfer.download(client, URI.create(file.url()), destination,
                            file.size(), file.sha256(), bytes -> progress.accept(new Progress(capability,
                                "Downloading " + entry.title(), previous + bytes, entry.downloadBytes())), cancelled);
                        downloaded += Files.size(destination);
                    }
                }
            }
            ResourceFileTransfer.checkCancelled(cancelled);
            validate(entry.capability(), installSettings(entry, staging, false));
            // The complete resource directory is installed before any owner setting refers to it.
            // Preserve any existing damaged or concurrent directory by publishing to an alternative name.
            Path destination = Files.exists(target)
                ? parent.resolve(entry.id() + "-" + UUID.randomUUID())
                : target;
            try {
                Files.move(staging, destination);
            } catch (FileAlreadyExistsException alreadyPresent) {
                destination = parent.resolve(entry.id() + "-" + UUID.randomUUID());
                Files.move(staging, destination);
            }
            return destination;
        } catch (RuntimeException | IOException failure) {
            try {
                ResourceFileTransfer.deleteTree(staging);
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private static java.util.function.LongConsumer throttledExtraction(
            Capability capability, CatalogEntry entry, Consumer<Progress> progress) {
        final long[] last = {0L};
        return bytes -> {
            long now = System.nanoTime();
            if (now - last[0] >= 100_000_000L || bytes >= entry.diskBytes()) {
                last[0] = now;
                progress.accept(new Progress(capability, "Extracting " + entry.title(), bytes, entry.diskBytes()));
            }
        };
    }

    private Optional<Path> resolveConfiguredDirectory(CatalogEntry entry, Map<String, String> currentSettings) {
        if (currentSettings == null || currentSettings.isEmpty()) {
            return Optional.empty();
        }
        Path candidateRoot = null;
        for (LocalField field : localFields(entry.capability())) {
            String configuredValue = currentSettings.get(field.key());
            String entryRel = entry.settings().get(field.key());
            if (blank(configuredValue) || blank(entryRel)) {
                return Optional.empty();
            }
            final Path configuredPath;
            final Path relPath;
            try {
                configuredPath = resolvePath(configuredValue, field.label());
                relPath = Path.of(entryRel.replace('\\', '/')).normalize();
            } catch (IOException | RuntimeException invalid) {
                return Optional.empty();
            }
            if (relPath.toString().isEmpty() || relPath.toString().equals(".")) {
                return Optional.empty();
            }
            if (!configuredPath.endsWith(relPath)) {
                return Optional.empty();
            }
            Path rootForField = configuredPath;
            for (int i = 0; i < relPath.getNameCount(); i++) {
                rootForField = rootForField.getParent();
                if (rootForField == null) {
                    return Optional.empty();
                }
            }
            if (candidateRoot == null) {
                candidateRoot = rootForField;
            } else if (!candidateRoot.equals(rootForField)) {
                return Optional.empty();
            }
        }
        if (candidateRoot == null || !Files.isDirectory(candidateRoot)
                || isStagingDirectory(candidateRoot.getFileName())) {
            return Optional.empty();
        }
        String dirName = candidateRoot.getFileName() == null ? "" : candidateRoot.getFileName().toString();
        boolean matchesId = dirName.equals(entry.id()) || dirName.startsWith(entry.id() + "-");
        boolean cryptographicallyVerifiable = !entry.files().isEmpty()
            && entry.files().stream().allMatch(file ->
                !file.archive() && file.sha256() != null && !file.sha256().isBlank());
        if (!matchesId && !cryptographicallyVerifiable) {
            return Optional.empty();
        }
        return Optional.of(candidateRoot);
    }

    private Optional<Path> findReusableInstallation(CatalogEntry entry, Path parent, Path primaryTarget,
                                                    BooleanSupplier cancelled) throws IOException {
        List<Path> candidates;
        try (var stream = Files.list(parent)) {
            candidates = stream.filter(Files::isDirectory)
                .filter(dir -> !dir.equals(primaryTarget))
                .filter(dir -> {
                    String name = dir.getFileName().toString();
                    return !isStagingName(name)
                        && (name.equals(entry.id()) || name.startsWith(entry.id() + "-"));
                })
                .sorted(Comparator.comparing(dir -> dir.getFileName().toString()))
                .toList();
        }
        for (Path candidate : candidates) {
            ResourceFileTransfer.checkCancelled(cancelled);
            try {
                validateInstalled(entry, candidate, cancelled);
                return Optional.of(candidate);
            } catch (IOException invalid) {
                // Skip damaged or incomplete candidate and continue scanning alternatives.
            }
        }
        return Optional.empty();
    }

    private static boolean isStagingDirectory(Path name) {
        return name != null && isStagingName(name.toString());
    }

    private static boolean isStagingName(String name) {
        return name.startsWith(".setup-") || name.startsWith("setup-");
    }

    private void validateInstalled(CatalogEntry entry, Path directory, BooleanSupplier cancelled)
            throws IOException {
        try (var entries = Files.list(directory)) {
            boolean hasStaging = entries.anyMatch(path -> isStagingDirectory(path.getFileName()));
            if (hasStaging) {
                throw new IOException("Incomplete installation in " + directory.getFileName()
                    + ": unfinished staging files present.");
            }
        }
        for (ResourceFile file : entry.files()) {
            ResourceFileTransfer.checkCancelled(cancelled);
            if (!file.archive()) {
                ResourceFileTransfer.verifyFile(ResourceFileTransfer.safeChild(directory, file.path()),
                    file.size(), file.sha256(), cancelled);
            }
        }
        validate(entry.capability(), installSettings(entry, directory, false));
    }

    private Map<String, String> installSettings(CatalogEntry entry, Path directory, boolean relative) throws IOException {
        var settings = new LinkedHashMap<>(entry.settings());
        for (LocalField field : localFields(entry.capability())) {
            var value = settings.get(field.key());
            if (value != null && !value.isBlank()) {
                Path target = ResourceFileTransfer.safeChild(directory, value);
                settings.put(field.key(),
                    relative && target.startsWith(root) ? root.relativize(target).toString() : target.toString());
            }
        }
        return settings;
    }

    private SettingPatch localSettings(Selection selection, Map<String, String> current,
                                       List<CatalogEntry> catalog) throws IOException {
        var capability = selection.capability();
        var result = new LinkedHashMap<String, String>();
        var clearKeys = new LinkedHashSet<String>();
        for (LocalField field : localFields(capability)) {
            Path selected = selection.localPaths().get(field.key());
            if (selected == null) {
                if (field.required()) {
                    throw new IOException("Choose " + field.label() + ".");
                }
                continue;
            }
            Path absolute = selected.isAbsolute() ? selected.normalize() : root.resolve(selected).normalize();
            result.put(field.key(), absolute.toString());
        }

        Set<String> paramKeys = modelParameterKeys(capability);
        for (var param : selection.parameters().entrySet()) {
            if (!paramKeys.contains(param.getKey())) {
                continue;
            }
            if (blank(param.getValue())) {
                clearKeys.add(param.getKey());
            } else {
                result.put(param.getKey(), param.getValue().strip());
            }
        }

        boolean sameResource = sameConfiguredPaths(capability, result, current);
        if (!sameResource) {
            // Only clear predecessor settings that still match a replaced catalog recommendation,
            // preserving owner-defined parameters.
            Optional<CatalogEntry> previousEntry = findConfiguredRecommendation(catalog, capability, current);
            if (previousEntry.isPresent()) {
                Map<String, String> prevDefaults = previousEntry.get().settings();
                for (String key : paramKeys) {
                    if (!selection.parameters().containsKey(key)
                            && prevDefaults.containsKey(key)
                            && Objects.equals(current.get(key), prevDefaults.get(key))) {
                        clearKeys.add(key);
                    }
                }
            }
            // When switching from a different NLI model to one that ships its own valid config.json
            // id2label metadata, do not let the predecessor model's nli.onnx.labels override it.
            if (capability == Capability.NLI
                    && !selection.parameters().containsKey("nli.onnx.labels")
                    && !blank(current.get("nli.onnx.model"))
                    && !blank(current.get("nli.onnx.labels"))) {
                Path selectedModel = resolvePath(result.get("nli.onnx.model"), "NLI model");
                if (hasValidNliConfigJson(selectedModel)) {
                    clearKeys.add("nli.onnx.labels");
                }
            }
            if (capability == Capability.OCR && !selection.parameters().containsKey("tesseract.language")) {
                var directory = resolvePath(result.get("tesseract.tessdata"), "Tesseract data folder");
                String existingLanguage = current.get("tesseract.language");
                if (!blank(existingLanguage) && isValidOcrLanguage(directory, existingLanguage)) {
                    clearKeys.remove("tesseract.language");
                } else if (!Files.isRegularFile(directory.resolve("eng.traineddata")) && Files.isDirectory(directory)) {
                    try (var files = Files.list(directory)) {
                        String detected = files.filter(Files::isRegularFile)
                            .map(path -> path.getFileName().toString())
                            .filter(name -> name.endsWith(".traineddata") && !name.equals("osd.traineddata"))
                            .map(name -> name.substring(0, name.length() - ".traineddata".length()))
                            .sorted().findFirst().orElse(null);
                        if (detected != null) {
                            result.put("tesseract.language", detected);
                            clearKeys.remove("tesseract.language");
                        }
                    }
                } else if (!blank(existingLanguage)) {
                    clearKeys.add("tesseract.language");
                }
            }
        }
        return new SettingPatch(Map.copyOf(result), Set.copyOf(clearKeys));
    }

    private boolean sameConfiguredPaths(Capability capability, Map<String, String> selectedValues,
                                        Map<String, String> current) {
        for (LocalField field : localFields(capability)) {
            String selected = selectedValues.get(field.key());
            String existing = current.get(field.key());
            if (blank(selected) && blank(existing)) {
                continue;
            }
            if (blank(selected) || blank(existing)) {
                return false;
            }
            try {
                if (!resolvePath(selected, field.label()).equals(resolvePath(existing, field.label()))) {
                    return false;
                }
            } catch (IOException invalid) {
                return false;
            }
        }
        return true;
    }

    private Optional<CatalogEntry> findConfiguredRecommendation(List<CatalogEntry> catalog, Capability capability,
                                                                Map<String, String> current) {
        if (catalog == null || catalog.isEmpty() || current == null || current.isEmpty()) {
            return Optional.empty();
        }
        for (CatalogEntry entry : catalog) {
            if (entry.capability() == capability && resolveConfiguredDirectory(entry, current).isPresent()) {
                return Optional.of(entry);
            }
        }
        return Optional.empty();
    }

    private static boolean hasValidNliConfigJson(Path model) {
        try {
            validateNliLabels(Map.of(), model);
            return true;
        } catch (IOException invalid) {
            return false;
        }
    }

    private static boolean isValidOcrLanguage(Path directory, String language) {
        if (!Files.isDirectory(directory) || blank(language)) {
            return false;
        }
        for (String code : language.split("\\+")) {
            try {
                Path trained = ResourceFileTransfer.safeChild(directory, code.strip() + ".traineddata");
                if (!Files.isRegularFile(trained) || Files.size(trained) == 0) {
                    return false;
                }
            } catch (IOException invalid) {
                return false;
            }
        }
        return true;
    }

    private void activate(Capability capability, Map<String, String> original,
                          Map<String, String> setValues, Set<String> clearKeys) throws IOException {
        // The Configuration editor uses the same class monitor when applying property patches.
        // Re-read immediately before activation so an intervening owner edit is preserved.
        synchronized (ConfigFileStore.class) {
            var current = readSettings();
            for (String key : allowedSettings(capability)) {
                String origValue = original.get(key);
                String currValue = current.get(key);
                if (!Objects.equals(origValue, currValue)) {
                    if (setValues.containsKey(key) && Objects.equals(setValues.get(key), currValue)) {
                        continue;
                    }
                    if (clearKeys.contains(key) && currValue == null) {
                        continue;
                    }
                    throw new IOException("Setting changed while setup was running: " + key
                        + ". The local resource is available but the owner's newer setting was preserved.");
                }
            }
            var existingByKey = new LinkedHashMap<String, ConfigFileStore.PropertyEntry>();
            if (Files.isRegularFile(settingsFile)) {
                for (ConfigFileStore.PropertyEntry entry : ConfigFileStore.readPropertyEntries(settingsFile)) {
                    existingByKey.putIfAbsent(entry.key(), entry);
                }
            }
            var changes = new ArrayList<ConfigFileStore.PropertyEntry>();
            for (var entry : setValues.entrySet()) {
                ConfigFileStore.PropertyEntry existing = existingByKey.get(entry.getKey());
                changes.add(existing != null
                    ? existing.withValue(entry.getValue(), true)
                    : new ConfigFileStore.PropertyEntry(entry.getKey(), entry.getValue(), "", "", true));
            }
            for (String key : clearKeys) {
                if (setValues.containsKey(key)) {
                    continue;
                }
                ConfigFileStore.PropertyEntry existing = existingByKey.get(key);
                if (existing != null && existing.active()) {
                    changes.add(existing.withValue("", false));
                } else if (current.containsKey(key)) {
                    changes.add(new ConfigFileStore.PropertyEntry(key, "", "", "", false));
                }
            }
            if (!changes.isEmpty()) {
                ConfigFileStore.writePropertyEntries(settingsFile, changes, "escorIA owner settings");
            }
        }
    }

    private Map<String, String> readSettings() throws IOException {
        return Files.notExists(settingsFile) ? Map.of() : ConfigFileStore.readProperties(settingsFile);
    }

    private void validate(Capability capability, Map<String, String> settings) throws IOException {
        for (LocalField field : localFields(capability)) {
            Path path = resolvePath(settings.get(field.key()), field.label());
            if (Files.notExists(path)) {
                throw new IOException("Incomplete or missing " + field.label() + ": " + path);
            }
            if (field.directory()) {
                if (!Files.isDirectory(path)) {
                    throw new IOException("Damaged or incompatible " + field.label() + " (expected a directory): " + path);
                }
            } else if (!Files.isRegularFile(path)) {
                throw new IOException("Damaged " + field.label() + " (not a regular file): " + path);
            } else if (Files.size(path) == 0) {
                throw new IOException("Damaged " + field.label() + " (0 bytes): " + path);
            }
        }
        switch (capability) {
            case EMBEDDING, QUESTION_ANSWERING -> validateTokenizer(resolvePath(
                settings.get(capability == Capability.EMBEDDING ? "embedding.onnx.tokenizer" : "qa.onnx.tokenizer"),
                "Tokenizer"));
            case NLI -> {
                validateTokenizer(resolvePath(settings.get("nli.onnx.tokenizer"), "NLI tokenizer"));
                validateNliLabels(settings, resolvePath(settings.get("nli.onnx.model"), "NLI model"));
            }
            case OCR -> {
                Path directory = resolvePath(settings.get("tesseract.tessdata"), "Tesseract data folder");
                String language = settings.get("tesseract.language");
                if (blank(language)) {
                    language = "eng";
                }
                for (String code : language.split("\\+")) {
                    Path trained = ResourceFileTransfer.safeChild(directory, code.strip() + ".traineddata");
                    if (Files.notExists(trained)) {
                        throw new IOException("Incompatible OCR resource: Tesseract language data is missing: "
                            + trained.getFileName());
                    }
                    if (!Files.isRegularFile(trained) || Files.size(trained) == 0) {
                        throw new IOException("Damaged OCR resource (empty or invalid file): "
                            + trained.getFileName());
                    }
                }
            }
            case SPEECH -> {
                Path directory = resolvePath(settings.get("vosk.model"), "Vosk model folder");
                if (!Files.isRegularFile(directory.resolve("am/final.mdl"))
                        || !Files.isRegularFile(directory.resolve("conf/model.conf"))
                        || !Files.isDirectory(directory.resolve("graph"))) {
                    throw new IOException("Incompatible speech resource: choose an unpacked Vosk model containing am, conf and graph directories.");
                }
            }
        }
    }

    private static void validateTokenizer(Path tokenizer) throws IOException {
        try {
            var json = JSON.readTree(tokenizer.toFile());
            if (!json.isObject() || !json.path("model").isObject()) {
                throw new IOException("Incompatible resource: expected a Hugging Face tokenizer.json file: " + tokenizer);
            }
        } catch (RuntimeException invalid) {
            throw new IOException("Incompatible resource: invalid tokenizer JSON: " + tokenizer, invalid);
        }
    }

    private static void validateNliLabels(Map<String, String> settings, Path model) throws IOException {
        String override = settings.get("nli.onnx.labels");
        var labels = new ArrayList<String>();
        if (blank(override)) {
            Path config = model.resolveSibling("config.json");
            if (!Files.isRegularFile(config)) {
                throw new IOException("Incompatible NLI model: choose an NLI model with config.json id2label metadata, or configure nli.onnx.labels.");
            }
            try {
                var values = JSON.readTree(config.toFile()).path("id2label");
                if (values.isObject() && values.size() == 3) {
                    for (int i = 0; i < 3; i++) labels.add(values.path(Integer.toString(i)).asString(""));
                }
            } catch (RuntimeException invalid) {
                throw new IOException("Incompatible NLI model: invalid config.json", invalid);
            }
        } else {
            labels.addAll(List.of(override.split(",", -1)));
        }
        var distinct = new HashSet<String>();
        for (String label : labels) {
            switch (label.strip().toUpperCase(Locale.ROOT)) {
                case "ENTAILMENT", "SUPPORTED" -> distinct.add("entailment");
                case "CONTRADICTION", "CONTRADICTED" -> distinct.add("contradiction");
                case "NEUTRAL" -> distinct.add("neutral");
                default -> { }
            }
        }
        if (labels.size() != 3 || distinct.size() != 3) {
            throw new IOException("Incompatible NLI model: requires distinct entailment, contradiction and neutral labels.");
        }
    }

    private Path resolvePath(String value, String label) throws IOException {
        if (blank(value)) {
            throw new IOException(label + " is not configured.");
        }
        try {
            Path path = Path.of(value.strip());
            return path.isAbsolute() ? path.normalize() : root.resolve(path).normalize();
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid path for " + label, invalid);
        }
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }

    private static String fingerprint(List<ResourceFile> files) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(JSON.writeValueAsBytes(files))).substring(0, 16);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError("SHA-256 unavailable", impossible);
        }
    }

    private static List<LocalField> localFields(Capability capability) {
        return switch (capability) {
            case EMBEDDING -> List.of(new LocalField("embedding.onnx.model", "Embedding ONNX model", false, true),
                new LocalField("embedding.onnx.tokenizer", "Embedding tokenizer.json", false, true));
            case NLI -> List.of(new LocalField("nli.onnx.model", "NLI ONNX model", false, true),
                new LocalField("nli.onnx.tokenizer", "NLI tokenizer.json", false, true));
            case QUESTION_ANSWERING -> List.of(new LocalField("qa.onnx.model", "QA ONNX model", false, true),
                new LocalField("qa.onnx.tokenizer", "QA tokenizer.json", false, true));
            case OCR -> List.of(new LocalField("tesseract.tessdata", "Tesseract data folder", true, true));
            case SPEECH -> List.of(new LocalField("vosk.model", "Unpacked Vosk model folder", true, true));
        };
    }

    private static Set<String> modelParameterKeys(Capability capability) {
        return switch (capability) {
            case EMBEDDING -> Set.of("embedding.onnx.maxTokens", "embedding.onnx.output", "embedding.onnx.pooling",
                "embedding.onnx.queryPrefix", "embedding.onnx.passagePrefix");
            case NLI -> Set.of("nli.onnx.maxTokens", "nli.onnx.output", "nli.onnx.labels");
            case QUESTION_ANSWERING -> Set.of("qa.onnx.maxTokens", "qa.onnx.startOutput", "qa.onnx.endOutput",
                "qa.onnx.noAnswerTokenIndex", "qa.onnx.windowChars", "qa.onnx.overlapChars", "qa.onnx.maxAnswerTokens");
            case OCR -> Set.of("tesseract.language");
            case SPEECH -> Set.of();
        };
    }

    private static Set<String> allowedSettings(Capability capability) {
        return switch (capability) {
            case EMBEDDING -> Set.of("embedding.onnx.model", "embedding.onnx.tokenizer",
                "embedding.onnx.maxTokens", "embedding.onnx.output", "embedding.onnx.pooling",
                "embedding.onnx.queryPrefix", "embedding.onnx.passagePrefix");
            case NLI -> Set.of("nli.onnx.model", "nli.onnx.tokenizer", "nli.onnx.maxTokens",
                "nli.onnx.output", "nli.onnx.labels");
            case QUESTION_ANSWERING -> Set.of("qa.onnx.model", "qa.onnx.tokenizer", "qa.onnx.maxTokens",
                "qa.onnx.startOutput", "qa.onnx.endOutput", "qa.onnx.noAnswerTokenIndex",
                "qa.onnx.windowChars", "qa.onnx.overlapChars", "qa.onnx.maxAnswerTokens");
            case OCR -> Set.of("tesseract.tessdata", "tesseract.language");
            case SPEECH -> Set.of("vosk.model");
        };
    }
}
