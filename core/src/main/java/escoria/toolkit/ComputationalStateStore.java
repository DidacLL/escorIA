package escoria.toolkit;

import escoria.protocol.ApplicationPaths;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * File-backed storage for named computational artifacts, not an Operation.
 * Each artifact is a JSON document containing its own compatibility metadata
 * and payload. Producers and consumers define the payload record and format.
 */
public final class ComputationalStateStore {
    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final ConcurrentHashMap<Path, ReentrantReadWriteLock> LOCKS = new ConcurrentHashMap<>();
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
    public record Metadata(String format, String modelId, Integer dimensions) {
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

    public record Artifact<T>(Metadata metadata, T payload) {
        public Artifact {
            Objects.requireNonNull(metadata);
            Objects.requireNonNull(payload);
        }
    }

    /** Replaces a named artifact only after serialization succeeds. */
    public <T> void save(String kind, String name, Metadata metadata, T payload) throws IOException {
        Path target = path(kind, name);
        var artifact = new Artifact<>(metadata, payload);
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), "state-", ".tmp");
        try {
            try (var out = Files.newOutputStream(temporary)) {
                JSON.writeValue(out, artifact);
            } catch (JacksonException failure) {
                throw unwrapIoException("Cannot write computational state: " + kind + "/" + name, failure);
            }
            var lock = lockFor(target).writeLock();
            lock.lock();
            try {
                moveReplacing(temporary, target);
            } finally {
                lock.unlock();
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
        return Files.isRegularFile(path(kind, name));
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
        Path target = path(kind, name);
        var type = JSON.getTypeFactory().constructParametricType(Artifact.class, payloadType);
        Artifact<T> artifact;
        var lock = lockFor(target).readLock();
        lock.lock();
        try (var in = Files.newInputStream(target)) {
            artifact = JSON.readValue(in, type);
        } catch (JacksonException failure) {
            throw unwrapIoException("Cannot read computational state: " + kind + "/" + name, failure);
        } finally {
            lock.unlock();
        }
        if (artifact == null || artifact.metadata() == null || artifact.payload() == null) {
            throw new IOException("Invalid computational state: " + kind + "/" + name);
        }
        return artifact;
    }

    private static ReentrantReadWriteLock lockFor(Path target) {
        return LOCKS.computeIfAbsent(target.toAbsolutePath().normalize(), ignored -> new ReentrantReadWriteLock());
    }

    private static void moveReplacing(Path temporary, Path target) throws IOException {
        int maxAttempts = 5;
        for (int attempt = 1; ; attempt++) {
            try {
                try {
                    Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                }
                return;
            } catch (AccessDeniedException denied) {
                if (attempt >= maxAttempts) {
                    throw denied;
                }
                try {
                    Thread.sleep(10L * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    denied.addSuppressed(interrupted);
                    throw denied;
                }
            }
        }
    }

    private static IOException unwrapIoException(String message, JacksonException failure) {
        return failure.getCause() instanceof IOException io ? io : new IOException(message, failure);
    }

    private Path path(String kind, String name) {
        return root.resolve(segment(kind)).resolve(segment(name) + ".json");
    }

    // Portable single path components; no traversal or Windows device names.
    private static String segment(String value) {
        if (value == null || !value.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,119}")
                || value.matches("(?i)CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9]")) {
            throw new IllegalArgumentException("Invalid computational state name: " + value);
        }
        return value;
    }
}
