package escoria.toolkit;

import escoria.protocol.ApplicationPaths;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.SoftReference;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * File-backed binary storage for named computational artifacts, not an Operation.
 *
 * <p>Writes are durable and atomic ({@code .tmp} → replace {@code .bin}) so preparation Operations
 * only report success once the artifact is on disk. Reads reuse a memory-sensitive cache validated
 * against on-disk modification time, file identity, and size. Eviction never changes persisted state.
 */
public final class ComputationalStateStore {

    private static final int IO_BUFFER_BYTES = 65_536;

    // Serialized size is a practical estimate for retained computational data; leave most of
    // the configured heap free for active Operations, and let the JVM reclaim payloads if needed.
    private static final long CACHE_BUDGET_BYTES = Runtime.getRuntime().maxMemory() / 8;
    private static final long MIN_ENTRY_WEIGHT_BYTES = 1_024;
    private static final ArtifactCache CACHE = new ArtifactCache(CACHE_BUDGET_BYTES);

    private static final class SoftEntry extends SoftReference<Artifact<?>> {
        final Path path;
        final FileTime mtime;
        final long size;
        final Object fileKey;
        final long weight;

        private SoftEntry(Path path, Artifact<?> artifact, ReferenceQueue<Artifact<?>> queue,
                          FileTime mtime, long size, Object fileKey, long weight) {
            super(artifact, queue);
            this.path = path;
            this.mtime = mtime;
            this.size = size;
            this.fileKey = fileKey;
            this.weight = weight;
        }

        private boolean matches(BasicFileAttributes attrs) {
            return size == attrs.size() && mtime.equals(attrs.lastModifiedTime())
                && Objects.equals(fileKey, attrs.fileKey());
        }
    }

    /** Access-ordered cache; the monitor covers metadata only, never filesystem access. */
    static final class ArtifactCache {
        private final long budget;
        private long estimatedBytes;
        private final ReferenceQueue<Artifact<?>> cleared = new ReferenceQueue<>();
        private final LinkedHashMap<Path, SoftEntry> entries = new LinkedHashMap<>(16, 0.75f, true);

        ArtifactCache(long budget) {
            this.budget = budget;
        }

        private void expungeCleared() {
            Reference<? extends Artifact<?>> ref;
            while ((ref = cleared.poll()) != null) {
                var entry = (SoftEntry) ref;
                if (entries.remove(entry.path, entry)) {
                    estimatedBytes -= entry.weight;
                }
            }
        }

        synchronized Artifact<?> get(Path path, BasicFileAttributes attrs) {
            expungeCleared();
            SoftEntry entry = entries.get(path);
            if (entry == null) {
                return null;
            }
            Artifact<?> artifact = entry.get();
            if (artifact == null || !entry.matches(attrs)) {
                remove(path);
                return null;
            }
            return artifact;
        }

        synchronized void put(Path path, Artifact<?> artifact, BasicFileAttributes attrs) {
            expungeCleared();
            remove(path);
            long weight = Math.max(MIN_ENTRY_WEIGHT_BYTES, attrs.size());
            // Keep at most one oversized entry as a soft reference so a working computation
            // can still reuse a large artifact when there is enough actual heap.
            while (!entries.isEmpty() && (weight > budget || estimatedBytes > budget - weight)) {
                estimatedBytes -= entries.pollFirstEntry().getValue().weight;
            }
            entries.put(path, new SoftEntry(path, artifact, cleared, attrs.lastModifiedTime(),
                attrs.size(), attrs.fileKey(), weight));
            estimatedBytes += weight;
        }

        synchronized void remove(Path path) {
            expungeCleared();
            SoftEntry previous = entries.remove(path);
            if (previous != null) {
                estimatedBytes -= previous.weight;
            }
        }

        synchronized long estimatedBytes() {
            expungeCleared();
            return estimatedBytes;
        }
    }

    private final Path root;

    public ComputationalStateStore() {
        this(ApplicationPaths.INFORMATION.resolve("computational"));
    }

    public ComputationalStateStore(Path root) {
        this.root = Objects.requireNonNull(root);
    }

    /** Uses the computational information directory of an explicitly selected application root. */
    public static ComputationalStateStore forApplicationRoot(Path root) {
        return new ComputationalStateStore(root.resolve("information").resolve("computational"));
    }

    /**
     * Format identifies the payload schema (including its version).
     * Model identity and dimensions are absent for non-vector artifacts.
     */
    public record Metadata(String format, String modelId, Integer dimensions) implements Serializable {
        public Metadata {
            if (format == null || format.isBlank()) {
                throw new IllegalArgumentException("Artifact format is required.");
            }
            if ((modelId == null) != (dimensions == null)
                    || (modelId != null && (modelId.isBlank() || dimensions <= 0))) {
                throw new IllegalArgumentException("Vector metadata requires a model identity and positive dimensions.");
            }
        }

        /**
         * Creates metadata for a non-vector artifact identified solely by its format schema.
         *
         * @param format non-blank payload format identifier (including schema version)
         * @return non-vector artifact metadata
         */
        public static Metadata format(String format) {
            return new Metadata(format, null, null);
        }

        /**
         * Creates metadata for a vector artifact bound to an embedding model and dimensionality.
         *
         * @param format non-blank payload format identifier
         * @param modelId non-blank embedding model identifier
         * @param dimensions positive vector dimensionality
         * @return vector artifact metadata
         */
        public static Metadata vectors(String format, String modelId, int dimensions) {
            return new Metadata(format, modelId, dimensions);
        }
    }

    public record Artifact<T>(Metadata metadata, T payload) implements Serializable {
        public Artifact {
            Objects.requireNonNull(metadata);
            Objects.requireNonNull(payload);
        }
    }

    /**
     * Persists a named artifact atomically to disk and updates the in-memory read cache under the
     * target path's write lock so concurrent readers never observe partial files or stale cache entries.
     */
    public <T> void save(String kind, String name, Metadata metadata, T payload) throws IOException {
        Path target = normalizedPath(kind, name);
        var artifact = new Artifact<>(metadata, payload);
        if (!(payload instanceof Serializable)) {
            throw new IOException("Computational state payload must be Serializable: " + payload.getClass().getName());
        }

        // Serialize to a sibling temp file outside the write lock so readers are not blocked during encoding.
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), "state-", ".tmp");
        Throwable primary = null;
        try {
            try (var out = new ObjectOutputStream(
                    new BufferedOutputStream(Files.newOutputStream(temporary), IO_BUFFER_BYTES))) {
                out.writeObject(artifact);
            }

            // Atomically replace the target file and refresh the cache under the per-path write lock.
            try (var lock = ToolkitFiles.writeLock(target)) {
                ToolkitFiles.moveReplacing(temporary, target);
                try {
                    BasicFileAttributes attrs = Files.readAttributes(target, BasicFileAttributes.class);
                    CACHE.put(target, artifact, attrs);
                } catch (IOException | RuntimeException failure) {
                    CACHE.remove(target);
                    throw failure;
                }
            }
        } catch (Throwable failure) {
            primary = failure;
            throw failure;
        } finally {
            ToolkitFiles.cleanupTemporary(temporary, primary);
        }
    }

    /** Returns true when a named artifact of the given kind is present on disk. */
    public boolean exists(String kind, String name) {
        if (kind == null || kind.isBlank() || name == null || name.isBlank()) {
            return false;
        }
        Path target = normalizedPath(kind, name);
        try (var lock = ToolkitFiles.readLock(target)) {
            if (Files.isRegularFile(target)) {
                return true;
            }
            CACHE.remove(target);
            return false;
        }
    }

    /**
     * Loads a typed artifact. Missing files and incompatible metadata are errors,
     * not empty state. A null expected model/dimension pair means non-vector state.
     */
    public <T> T load(String kind, String name, Metadata expected, Class<T> payloadType)
            throws IOException {
        Objects.requireNonNull(expected);
        Artifact<T> artifact = read(kind, name, payloadType);
        if (!expected.equals(artifact.metadata())) {
            throw new IOException("Incompatible computational state: " + kind + "/" + name);
        }
        return artifact.payload();
    }

    /** Reads metadata and payload together, serving from RAM when the on-disk file is unchanged. */
    public <T> Artifact<T> read(String kind, String name, Class<T> payloadType) throws IOException {
        Objects.requireNonNull(payloadType);
        Path target = normalizedPath(kind, name);

        // Hold the per-path read lock across stat, cache check, and fallback deserialization so
        // a cold read can never overwrite a fresher concurrent save.
        try (var lock = ToolkitFiles.readLock(target)) {
            return readArtifactUnderLock(target, kind, name, payloadType)
                    .orElseThrow(() -> new NoSuchFileException(target.toString()));
        }
    }

    /**
     * Finds a typed artifact if present on disk, verifying expected metadata and payload type.
     *
     * @param <T> expected payload type
     * @param kind artifact kind directory name
     * @param name artifact name
     * @param expected expected metadata schema
     * @param payloadType expected payload class
     * @return the persisted payload when present, or {@link Optional#empty()} when absent
     * @throws IOException if the stored metadata or payload type is incompatible or unreadable
     */
    public <T> Optional<T> find(String kind, String name, Metadata expected, Class<T> payloadType)
            throws IOException {
        Objects.requireNonNull(expected);
        Optional<Artifact<T>> artifact = findArtifact(kind, name, payloadType);
        if (artifact.isEmpty()) {
            return Optional.empty();
        }
        if (!expected.equals(artifact.get().metadata())) {
            throw new IOException("Incompatible computational state: " + kind + "/" + name);
        }
        return Optional.of(artifact.get().payload());
    }

    /**
     * Finds an artifact (metadata and payload) if present on disk, serving from the in-memory
     * cache when the on-disk file is unchanged.
     *
     * @param <T> expected payload type
     * @param kind artifact kind directory name
     * @param name artifact name
     * @param payloadType expected payload class
     * @return the persisted artifact when present, or {@link Optional#empty()} when absent
     * @throws IOException if the stored payload type is incompatible or unreadable
     */
    public <T> Optional<Artifact<T>> findArtifact(String kind, String name, Class<T> payloadType)
            throws IOException {
        Objects.requireNonNull(payloadType);
        Path target = normalizedPath(kind, name);

        try (var lock = ToolkitFiles.readLock(target)) {
            return readArtifactUnderLock(target, kind, name, payloadType);
        }
    }

    /**
     * Atomically reads, transforms, and persists an artifact under the target path's write lock.
     *
     * <p>When no artifact exists on disk, the {@code updater} receives {@link Optional#empty()}.
     * Parent directories and temporary files are created only after {@code updater} returns a
     * non-null {@link Serializable} payload.
     *
     * @param <T> payload type
     * @param kind artifact kind directory name
     * @param name artifact name
     * @param metadata expected metadata for existing artifacts and metadata for the persisted value
     * @param payloadType expected payload class
     * @param updater function computing the replacement payload from the current optional payload
     * @return the persisted payload returned by {@code updater}
     * @throws IOException if existing state is incompatible, the updated payload is not
     *     {@link Serializable}, or an I/O error occurs
     */
    public <T> T update(
            String kind,
            String name,
            Metadata metadata,
            Class<T> payloadType,
            Function<Optional<T>, T> updater) throws IOException {
        Path target = normalizedPath(kind, name);
        Objects.requireNonNull(metadata);
        Objects.requireNonNull(payloadType);
        Objects.requireNonNull(updater);

        try (var lock = ToolkitFiles.writeLock(target)) {
            Optional<Artifact<T>> existing = readArtifactUnderLock(target, kind, name, payloadType);
            if (existing.isPresent() && !metadata.equals(existing.get().metadata())) {
                throw new IOException("Incompatible computational state: " + kind + "/" + name);
            }

            boolean persisted = false;
            try {
                T updated = updater.apply(existing.map(Artifact::payload));
                Objects.requireNonNull(updated, "Computational state payload must not be null.");
                if (!(updated instanceof Serializable)) {
                    throw new IOException("Computational state payload must be Serializable: " + updated.getClass().getName());
                }

                var artifact = new Artifact<>(metadata, updated);
                Files.createDirectories(target.getParent());
                Path temporary = Files.createTempFile(target.getParent(), "state-", ".tmp");
                Throwable primary = null;
                try {
                    try (var out = new ObjectOutputStream(
                            new BufferedOutputStream(Files.newOutputStream(temporary), IO_BUFFER_BYTES))) {
                        out.writeObject(artifact);
                    }
                    ToolkitFiles.moveReplacing(temporary, target);
                    BasicFileAttributes attrs = Files.readAttributes(target, BasicFileAttributes.class);
                    CACHE.put(target, artifact, attrs);
                    persisted = true;
                    return updated;
                } catch (Throwable failure) {
                    primary = failure;
                    throw failure;
                } finally {
                    ToolkitFiles.cleanupTemporary(temporary, primary);
                }
            } finally {
                if (!persisted) {
                    CACHE.remove(target);
                }
            }
        }
    }

    /**
     * Deletes a named artifact if present on disk and evicts any cached entry.
     *
     * @param kind artifact kind directory name
     * @param name artifact name
     * @return {@code true} if an artifact file existed and was deleted
     * @throws IOException if deletion fails
     */
    public boolean delete(String kind, String name) throws IOException {
        Path target = normalizedPath(kind, name);
        try (var lock = ToolkitFiles.writeLock(target)) {
            boolean deleted = Files.deleteIfExists(target);
            CACHE.remove(target);
            return deleted;
        }
    }

    /**
     * Lists all valid artifact names currently stored under the given kind directory.
     *
     * @param kind artifact kind directory name
     * @return sorted immutable list of artifact names (without the {@code .bin} extension),
     *     or an empty list if the kind directory does not exist
     * @throws IOException if listing the directory fails
     */
    public List<String> list(String kind) throws IOException {
        Path dir = root.resolve(ToolkitFiles.requireSegment(kind, "computational state name"))
                .toAbsolutePath()
                .normalize();
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(dir)) {
            return entries
                    .filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(fileName -> fileName.endsWith(".bin"))
                    .map(fileName -> fileName.substring(0, fileName.length() - 4))
                    .filter(ToolkitFiles::isValidSegment)
                    .sorted()
                    .toList();
        }
    }

    private <T> Optional<Artifact<T>> readArtifactUnderLock(
            Path target,
            String kind,
            String name,
            Class<T> payloadType) throws IOException {
        BasicFileAttributes attrs;
        try {
            attrs = Files.readAttributes(target, BasicFileAttributes.class);
        } catch (NoSuchFileException missing) {
            CACHE.remove(target);
            return Optional.empty();
        }

        Artifact<?> cached = CACHE.get(target, attrs);
        if (cached != null) {
            return Optional.of(castArtifact(cached, kind, name, payloadType));
        }

        // Cache miss (cold start or external file edit): deserialize from .bin on disk.
        Artifact<?> loaded;
        try (var in = new ObjectInputStream(
                new BufferedInputStream(Files.newInputStream(target), IO_BUFFER_BYTES))) {
            Object raw = in.readObject();
            if (!(raw instanceof Artifact<?> artifact) || artifact.metadata() == null || artifact.payload() == null) {
                throw new IOException("Invalid computational state: " + kind + "/" + name);
            }
            loaded = artifact;
        } catch (ClassNotFoundException | ClassCastException failure) {
            throw new IOException("Cannot read computational state: " + kind + "/" + name, failure);
        }

        Artifact<T> typed = castArtifact(loaded, kind, name, payloadType);
        CACHE.put(target, loaded, attrs);
        return Optional.of(typed);
    }

    @SuppressWarnings("unchecked")
    private static <T> Artifact<T> castArtifact(
        Artifact<?> raw,
        String kind,
        String name,
        Class<T> payloadType
    ) throws IOException {
        if (!payloadType.isInstance(raw.payload())) {
            throw new IOException("Incompatible payload type for computational state: " + kind + "/" + name);
        }
        return (Artifact<T>) raw;
    }

    private Path normalizedPath(String kind, String name) {
        return root.resolve(ToolkitFiles.requireSegment(kind, "computational state name"))
                .resolve(ToolkitFiles.requireSegment(name, "computational state name") + ".bin")
                .toAbsolutePath()
                .normalize();
    }
}
