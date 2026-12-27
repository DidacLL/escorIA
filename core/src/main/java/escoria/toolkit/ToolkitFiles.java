package escoria.toolkit;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.regex.Pattern;

/**
 * Package-private filesystem helpers shared by toolkit persistence stores.
 */
final class ToolkitFiles {

    private static final Pattern WINDOWS_RESERVED_DEVICE_NAME =
            Pattern.compile("^(?:CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³])(?:\\..*)?$", Pattern.CASE_INSENSITIVE);

    private static final ConcurrentHashMap<Path, ReentrantReadWriteLock> LOCKS =
            new ConcurrentHashMap<>();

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

    static ReentrantReadWriteLock lockFor(Path target) {
        return LOCKS.computeIfAbsent(target, ignored -> new ReentrantReadWriteLock());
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
