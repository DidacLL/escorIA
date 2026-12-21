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
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * File-backed binary storage for named computational artifacts, not an Operation.
 *
 * <p>Writes are durable and atomic ({@code .tmp} → replace {@code .bin}) so preparation Operations
 * only report success once the artifact is on disk. Reads hit an in-memory cache validated against
 * on-disk modification time and file size, avoiding repeated binary deserialization on hot paths.
 */
public final class ComputationalStateStore {

    private static final int IO_BUFFER_BYTES = 65_536;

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
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** Returns true when a named artifact of the given kind is present on disk. */
    public boolean exists(String kind, String name) {
        if (kind == null || kind.isBlank() || name == null || name.isBlank()) {
            return false;
        }
        Path target = normalizedPath(kind, name);
        if (Files.isRegularFile(target)) {
            return true;
        }
        CACHE.remove(target);
        return false;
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
            BasicFileAttributes attrs;
            try {
                attrs = Files.readAttributes(target, BasicFileAttributes.class);
            } catch (NoSuchFileException missing) {
                CACHE.remove(target);
                throw missing;
            }

            long mtime = attrs.lastModifiedTime().toMillis();
            long size = attrs.size();
            CacheEntry cached = CACHE.get(target);
            if (cached != null && cached.diskMtime() == mtime && cached.diskSize() == size) {
                return castArtifact(cached.artifact(), kind, name, payloadType);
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
            return typed;
        } finally {
            readLock.unlock();
        }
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
        if (value == null || !value.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,119}")) {
            throw new IllegalArgumentException("Invalid computational state name: " + value);
        }
        return value;
    }
}
