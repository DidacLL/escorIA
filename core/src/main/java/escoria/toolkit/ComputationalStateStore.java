package escoria.toolkit;

import escoria.protocol.ApplicationPaths;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * File-backed binary storage for named computational artifacts, not an Operation.
 *
 * <p>Writes are durable and atomic ({@code .tmp} → replace {@code .bin}) so preparation Operations
 * only report success once the artifact is on disk. Reads hit an in-memory cache validated against
 * on-disk modification time and file size, avoiding repeated binary deserialization on hot paths.
 */
public final class ComputationalStateStore {

    private static final int IO_BUFFER_BYTES = 65_536;

    private static final Pattern PORTABLE_SEGMENT =
            Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,119}");

    private static final Pattern WINDOWS_RESERVED_DEVICE_NAME =
            Pattern.compile("^(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])$", Pattern.CASE_INSENSITIVE);

    private record CacheEntry(Artifact<?> artifact, long diskMtime, long diskSize) {}

    private static final ConcurrentHashMap<Path, ReentrantReadWriteLock> LOCKS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Path, CacheEntry> CACHE = new ConcurrentHashMap<>();

    private final Path root;

    public ComputationalStateStore() {
        this(ApplicationPaths.INFORMATION.resolve("computational"));
    }

    public ComputationalStateStore(Path root) {
        this.root = Objects.requireNonNull(root);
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
            var writeLock = lockFor(target).writeLock();
            writeLock.lock();
            try {
                moveReplacing(temporary, target);
                BasicFileAttributes attrs = Files.readAttributes(target, BasicFileAttributes.class);
                CACHE.put(target, new CacheEntry(
                    artifact, attrs.lastModifiedTime().toMillis(), attrs.size()
                ));
            } finally {
                writeLock.unlock();
            }
        } catch (Throwable failure) {
            primary = failure;
            throw failure;
        } finally {
            cleanupTemporary(temporary, primary);
        }
    }

    /** Returns true when a named artifact of the given kind is present on disk. */
    public boolean exists(String kind, String name) {
        if (kind == null || kind.isBlank() || name == null || name.isBlank()) {
            return false;
        }
        Path target = normalizedPath(kind, name);
        var readLock = lockFor(target).readLock();
        readLock.lock();
        try {
            if (Files.isRegularFile(target)) {
                return true;
            }
            CACHE.remove(target);
            return false;
        } finally {
            readLock.unlock();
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
        var readLock = lockFor(target).readLock();
        readLock.lock();
        try {
            return readArtifactUnderLock(target, kind, name, payloadType)
                    .orElseThrow(() -> new NoSuchFileException(target.toString()));
        } finally {
            readLock.unlock();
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

        var readLock = lockFor(target).readLock();
        readLock.lock();
        try {
            return readArtifactUnderLock(target, kind, name, payloadType);
        } finally {
            readLock.unlock();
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

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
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
                    moveReplacing(temporary, target);
                    BasicFileAttributes attrs = Files.readAttributes(target, BasicFileAttributes.class);
                    CACHE.put(target, new CacheEntry(
                            artifact, attrs.lastModifiedTime().toMillis(), attrs.size()
                    ));
                    persisted = true;
                    return updated;
                } catch (Throwable failure) {
                    primary = failure;
                    throw failure;
                } finally {
                    cleanupTemporary(temporary, primary);
                }
            } finally {
                if (!persisted) {
                    CACHE.remove(target);
                }
            }
        } finally {
            writeLock.unlock();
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
        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            boolean deleted = Files.deleteIfExists(target);
            CACHE.remove(target);
            return deleted;
        } finally {
            writeLock.unlock();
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
        Path dir = root.resolve(segment(kind)).toAbsolutePath().normalize();
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(dir)) {
            return entries
                    .filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(fileName -> fileName.endsWith(".bin"))
                    .map(fileName -> fileName.substring(0, fileName.length() - 4))
                    .filter(ComputationalStateStore::isValidSegment)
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

        long mtime = attrs.lastModifiedTime().toMillis();
        long size = attrs.size();
        CacheEntry cached = CACHE.get(target);
        if (cached != null && cached.diskMtime() == mtime && cached.diskSize() == size) {
            return Optional.of(castArtifact(cached.artifact(), kind, name, payloadType));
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
        CACHE.put(target, new CacheEntry(loaded, mtime, size));
        return Optional.of(typed);
    }

    private static ReentrantReadWriteLock lockFor(Path target) {
        return LOCKS.computeIfAbsent(target, ignored -> new ReentrantReadWriteLock());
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

    private static void cleanupTemporary(Path temporary, Throwable primary) throws IOException {
        try {
            Files.deleteIfExists(temporary);
        } catch (IOException cleanupFailure) {
            if (primary != null) {
                primary.addSuppressed(cleanupFailure);
            } else {
                throw cleanupFailure;
            }
        }
    }

    private static void moveReplacing(Path temporary, Path target) throws IOException {
        try {
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private Path normalizedPath(String kind, String name) {
        return root.resolve(segment(kind)).resolve(segment(name) + ".bin").toAbsolutePath().normalize();
    }

    // Portable single path component; rejects traversal and path separators across platforms.
    private static String segment(String value) {
        if (!isValidSegment(value)) {
            throw new IllegalArgumentException("Invalid computational state name: " + value);
        }
        return value;
    }

    private static boolean isValidSegment(String value) {
        return value != null
                && PORTABLE_SEGMENT.matcher(value).matches()
                && !WINDOWS_RESERVED_DEVICE_NAME.matcher(value).matches();
    }
}
