package escoria.toolkit;

import escoria.protocol.ApplicationPaths;

import org.jdbi.v3.core.HandleCallback;
import org.jdbi.v3.core.Jdbi;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteConnection;
import org.sqlite.SQLiteDataSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight, cached WAL-mode SQLite + Jdbi helper for Routine- and Operation-owned structured
 * stores (including FTS5 full-text indexes) under {@link ApplicationPaths#INFORMATION}.
 *
 * <p>Unlike {@link RetainedInformation} (human-readable files rewritten whole) or
 * {@link ComputationalStateStore} (binary artifacts), {@code ToolkitDatabase} supports growing
 * structured tables and incremental queries. Application-root stores live under information/;
 * reserve Core's own runtime database for Core.
 */
public final class ToolkitDatabase {

    private static final int DEFAULT_BUSY_TIMEOUT_MS = 5_000;
    private static final ConcurrentHashMap<Path, Jdbi> CACHE = new ConcurrentHashMap<>();

    private ToolkitDatabase() {}

    /**
     * Resolves and opens a cached WAL-mode SQLite {@link Jdbi} instance at
     * {@code <information>/<namespace>/<name>.db} for the default application root.
     */
    public static Jdbi open(String namespace, String name) throws IOException {
        return openForApplicationRoot(ApplicationPaths.ROOT, namespace, name);
    }

    /**
     * Resolves and opens a cached WAL-mode SQLite {@link Jdbi} instance at
     * {@code <root>/information/<namespace>/<name>.db}.
     */
    public static Jdbi openForApplicationRoot(Path root, String namespace, String name) throws IOException {
        return open(resolvePath(root, namespace, name));
    }

    /**
     * Computes the normalized path {@code <root>/information/<namespace>/<name>.db},
     * validating both path segments against traversal and invalid filename characters.
     */
    public static Path resolvePath(Path root, String namespace, String name) {
        Objects.requireNonNull(root, "Application root must not be null.");
        String safeNamespace = ToolkitFiles.requireSegment(namespace, "database namespace");
        String safeName = ToolkitFiles.requireSegment(name, "database name");
        if (safeName.toLowerCase(Locale.ROOT).endsWith(".db")) {
            safeName = safeName.substring(0, safeName.length() - 3);
            ToolkitFiles.requireSegment(safeName, "database name");
        }
        return root.toAbsolutePath().normalize()
            .resolve("information")
            .resolve(safeNamespace)
            .resolve(safeName + ".db")
            .normalize();
    }

    /**
     * Opens (or returns the cached) WAL-mode SQLite {@link Jdbi} instance for an explicit file path.
     *
     * <p>Configures {@code journal_mode=WAL}, {@code synchronous=NORMAL},
     * {@code foreign_keys=ON}, and {@code busy_timeout=5000ms}.
     */
    public static Jdbi open(Path databaseFile) throws IOException {
        Objects.requireNonNull(databaseFile, "Database file path must not be null.");
        Path normalized = databaseFile.toAbsolutePath().normalize();
        Path fileName = normalized.getFileName();
        if (fileName == null || fileName.toString().isBlank()) {
            throw new IllegalArgumentException("Database path must name a file: " + databaseFile);
        }
        Path parent = normalized.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        return CACHE.computeIfAbsent(normalized, ToolkitDatabase::createJdbi);
    }

    /** Executes a write transaction with SQLite's writer reservation acquired at its start.
     * Ordinary reads and other transactions retain the configured default behavior.
     */
    public static <T, X extends Exception> T writeTransaction(Jdbi jdbi, HandleCallback<T, X> action) throws X {
        return jdbi.withHandle(handle -> {
            var config = ((SQLiteConnection) handle.getConnection()).getConnectionConfig();
            var previousMode = config.getTransactionMode();
            config.setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE);
            try {
                return handle.inTransaction(action);
            } finally {
                config.setTransactionMode(previousMode);
            }
        });
    }

    /** Removes a cached {@link Jdbi} instance for the given database file path. */
    public static void evict(Path databaseFile) {
        if (databaseFile == null) {
            return;
        }
        CACHE.remove(databaseFile.toAbsolutePath().normalize());
    }

    /** Clears all cached {@link Jdbi} instances. */
    public static void clearCache() {
        CACHE.clear();
    }

    private static Jdbi createJdbi(Path normalized) {
        var config = new SQLiteConfig();
        config.setJournalMode(SQLiteConfig.JournalMode.WAL);
        config.setSynchronous(SQLiteConfig.SynchronousMode.NORMAL);
        config.enforceForeignKeys(true);
        config.setBusyTimeout(DEFAULT_BUSY_TIMEOUT_MS);

        var dataSource = new SQLiteDataSource(config);
        dataSource.setUrl("jdbc:sqlite:" + normalized);
        return Jdbi.create(dataSource);
    }
}
