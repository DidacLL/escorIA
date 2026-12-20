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
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * File-backed binary storage for named computational artifacts, not an Operation.
 *
 * <p>Artifacts are retained in an in-memory cache validated against on-disk modification time and
 * size, and persisted asynchronously as {@code .bin} files on a single background writer thread so
 * computational threads never block on disk I/O.
 */
public final class ComputationalStateStore {

    private static final Logger LOGGER = Logger.getLogger(ComputationalStateStore.class.getName());
    private static final int IO_BUFFER_BYTES = 65_536;

    private record CacheEntry(
        Artifact<?> artifact,
        long generation,
        boolean pendingWrite,
        long diskMtime,
        long diskSize
    ) {}

    private static final ConcurrentHashMap<Path, CacheEntry> CACHE = new ConcurrentHashMap<>();
    private static final AtomicLong GENERATION = new AtomicLong();
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(runnable -> {
        var thread = new Thread(runnable, "escoria-state-writer");
        thread.setDaemon(true);
        return thread;
    });

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(ComputationalStateStore::flush, "escoria-state-flush"));
    }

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
     * Updates the in-memory cache immediately and enqueues atomic binary persistence on the
     * background writer thread without blocking the calling computational thread.
     */
    public <T> void save(String kind, String name, Metadata metadata, T payload) throws IOException {
        Path target = normalizedPath(kind, name);
        var artifact = new Artifact<>(metadata, payload);
        if (!(payload instanceof Serializable)) {
            throw new IOException("Computational state payload must be Serializable: " + payload.getClass().getName());
        }

        long gen = GENERATION.incrementAndGet();
        CACHE.put(target, new CacheEntry(artifact, gen, true, -1L, -1L));

        WRITER.execute(() -> persistAsync(target, artifact, gen));
    }

    /** Waits for all previously enqueued asynchronous writes to finish flushing to disk. */
    public static void flush() {
        try {
            WRITER.submit(() -> {}).get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException failure) {
            LOGGER.log(Level.WARNING, "Failed while flushing computational state writes", failure.getCause());
        }
    }

    /** Returns true when a named artifact of the given kind is present in cache or on disk. */
    public boolean exists(String kind, String name) {
        if (kind == null || kind.isBlank() || name == null || name.isBlank()) {
            return false;
        }
        Path target = normalizedPath(kind, name);
        CacheEntry cached = CACHE.get(target);
        if (cached != null && cached.pendingWrite()) {
            return true;
        }
        if (Files.isRegularFile(target)) {
            return true;
        }
        if (cached != null) {
            CACHE.remove(target, cached);
        }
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

    /** Reads metadata and payload together when the consumer derives compatibility from the source. */
    public <T> Artifact<T> read(String kind, String name, Class<T> payloadType) throws IOException {
        Objects.requireNonNull(payloadType);
        Path target = normalizedPath(kind, name);
        CacheEntry cached = CACHE.get(target);
        if (cached != null) {
            if (cached.pendingWrite()) {
                return castArtifact(cached.artifact(), kind, name, payloadType);
            }
            try {
                BasicFileAttributes attrs = Files.readAttributes(target, BasicFileAttributes.class);
                if (attrs.lastModifiedTime().toMillis() == cached.diskMtime()
                        && attrs.size() == cached.diskSize()) {
                    return castArtifact(cached.artifact(), kind, name, payloadType);
                }
            } catch (NoSuchFileException missing) {
                CACHE.remove(target, cached);
                throw missing;
            }
        }

        BasicFileAttributes attrs = Files.readAttributes(target, BasicFileAttributes.class);
        Artifact<?> loaded;
        try (var in = new ObjectInputStream(new BufferedInputStream(Files.newInputStream(target), IO_BUFFER_BYTES))) {
            Object raw = in.readObject();
            if (!(raw instanceof Artifact<?> artifact) || artifact.metadata() == null || artifact.payload() == null) {
                throw new IOException("Invalid computational state: " + kind + "/" + name);
            }
            loaded = artifact;
        } catch (ClassNotFoundException | ClassCastException failure) {
            throw new IOException("Cannot read computational state: " + kind + "/" + name, failure);
        }

        Artifact<T> typed = castArtifact(loaded, kind, name, payloadType);
        long mtime = attrs.lastModifiedTime().toMillis();
        long size = attrs.size();
        CACHE.compute(target, (key, existing) -> {
            if (existing != null && existing.pendingWrite()) {
                return existing;
            }
            return new CacheEntry(loaded, GENERATION.incrementAndGet(), false, mtime, size);
        });
        return typed;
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

    private static void persistAsync(Path target, Artifact<?> artifact, long generation) {
        CacheEntry current = CACHE.get(target);
        if (current != null && current.generation() != generation) {
            return;
        }
        Path temporary = null;
        try {
            Files.createDirectories(target.getParent());
            temporary = Files.createTempFile(target.getParent(), "state-", ".tmp");
            try (var out = new ObjectOutputStream(
                    new BufferedOutputStream(Files.newOutputStream(temporary), IO_BUFFER_BYTES))) {
                out.writeObject(artifact);
            }
            moveReplacing(temporary, target);
            BasicFileAttributes attrs = Files.readAttributes(target, BasicFileAttributes.class);
            long mtime = attrs.lastModifiedTime().toMillis();
            long size = attrs.size();
            CACHE.computeIfPresent(target, (key, entry) ->
                entry.generation() == generation
                    ? new CacheEntry(entry.artifact(), generation, false, mtime, size)
                    : entry
            );
        } catch (IOException failure) {
            LOGGER.log(Level.WARNING, "Cannot write computational state: " + target, failure);
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                    // Best-effort cleanup of temp file.
                }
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
        if (value == null || !value.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,119}")) {
            throw new IllegalArgumentException("Invalid computational state name: " + value);
        }
        return value;
    }
}
