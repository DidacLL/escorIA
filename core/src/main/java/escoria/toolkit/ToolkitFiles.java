package escoria.toolkit;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.regex.Pattern;

/**
 * Package-private filesystem helpers shared by toolkit persistence stores.
 */
final class ToolkitFiles {

    private static final Pattern WINDOWS_RESERVED_DEVICE_NAME =
            Pattern.compile("^(?:CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³])(?:\\..*)?$", Pattern.CASE_INSENSITIVE);

    private static final ConcurrentHashMap<Path, LockEntry> LOCKS = new ConcurrentHashMap<>();

    private static final class LockEntry {
        private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
        // Updated exclusively inside the map's compute operation for this path.
        private int references;
    }

    /** A single held path lock, released when its lexical scope exits. */
    static final class LockLease implements AutoCloseable {
        private final Path target;
        private final LockEntry entry;
        private final Lock lock;
        private boolean closed;

        private LockLease(Path target, LockEntry entry, Lock lock) {
            this.target = target;
            this.entry = entry;
            this.lock = lock;
        }

        @Override
        public void close() {
            if (!closed) {
                lock.unlock();
                closed = true;
                release(target, entry);
            }
        }
    }

    private ToolkitFiles() {}

    static boolean isValidSegment(String value) {
        // Preserve the owner's actual filename. Only reject names that cannot identify a
        // portable single path segment (including Windows device names and normalized endings).
        return value != null && !value.isBlank()
                && !value.endsWith(".") && !value.endsWith(" ")
                && value.chars().noneMatch(character -> character < 32 || "<>:\"/\\|?*".indexOf(character) >= 0)
                && !WINDOWS_RESERVED_DEVICE_NAME.matcher(value).matches();
    }

    static String requireSegment(String value, String description) {
        if (!isValidSegment(value)) {
            throw new IllegalArgumentException("Invalid " + description + ": " + value);
        }
        return value;
    }

    static LockLease readLock(Path target) {
        return acquire(target, false);
    }

    static LockLease writeLock(Path target) {
        return acquire(target, true);
    }

    private static LockLease acquire(Path target, boolean write) {
        // Count a waiter before it can block. An entry cannot disappear while any thread
        // is holding, acquiring, or recursively acquiring a lock for this path.
        LockEntry entry = LOCKS.compute(target, (path, current) -> {
            LockEntry selected = current == null ? new LockEntry() : current;
            selected.references++;
            return selected;
        });
        try {
            Lock lock = write ? entry.lock.writeLock() : entry.lock.readLock();
            var lease = new LockLease(target, entry, lock);
            lock.lock();
            return lease;
        } catch (RuntimeException | Error failure) {
            release(target, entry);
            throw failure;
        }
    }

    private static void release(Path target, LockEntry entry) {
        // Unlock happens before releasing the registry reference. A racing acquirer
        // either keeps this entry alive or creates a new lock after the last user has left.
        LOCKS.compute(target, (path, current) -> {
            if (current != entry) {
                throw new IllegalStateException("File lock lease is no longer registered: " + target);
            }
            return --entry.references == 0 ? null : entry;
        });
    }

    static int activeLockCount() {
        return LOCKS.size();
    }

    static void moveReplacing(Path temporary, Path target) throws IOException {
        try {
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static void cleanupTemporary(Path temporary, Throwable primary) throws IOException {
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
}
