package escoria.core;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import escoria.protocol.ApplicationPaths;

/**
 * Trigger fired when a new regular file arrives in a configured directory.
 *
 * <p>All enabled {@code DirectoryTrigger} instances share a single lazily started
 * {@link WatchService} platform thread that shuts down automatically when the last instance closes.
 */
public final class DirectoryTrigger extends Trigger {

    private static final Logger logger = Logger.getLogger(DirectoryTrigger.class.getName());
    private static final Object POOL_LOCK = new Object();
    private static SharedWatcher sharedWatcher;

    /**
     * Configuration record for directory watching.
     *
     * @param directory absolute path or path relative to {@link ApplicationPaths#ROOT}
     * @param extensions optional file extensions (e.g. {@code [".pdf", ".docx"]}); empty matches all files
     */
    public record Config(String directory, List<String> extensions) {}

    private final Config config;
    private final Path resolvedDirectory;
    private final List<String> normalizedExtensions;
    private AutoCloseable registration;

    public DirectoryTrigger(
        Core core,
        UUID id,
        String name,
        Config config,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled
    ) {
        super(core, id, name, operationClass, input, enabled);
        if (config == null || config.directory() == null || config.directory().isBlank()) {
            throw new IllegalArgumentException("DirectoryTrigger requires a non-blank directory.");
        }
        this.config = config;
        this.resolvedDirectory = ApplicationPaths.ROOT
            .resolve(config.directory().strip())
            .toAbsolutePath()
            .normalize();
        this.normalizedExtensions = config.extensions() == null
            ? List.of()
            : config.extensions().stream()
                .filter(Objects::nonNull)
                .map(ext -> ext.strip().toLowerCase(Locale.ROOT))
                .filter(ext -> !ext.isEmpty())
                .map(ext -> ext.startsWith(".") ? ext : "." + ext)
                .toList();
    }

    @Override
    public Config getConfig() {
        return config;
    }

    public Path getResolvedDirectory() {
        return resolvedDirectory;
    }

    @Override
    protected void start() throws IOException {
        Files.createDirectories(resolvedDirectory);
        registration = register(resolvedDirectory, this::onFileCreated);
    }

    private void onFileCreated(Path file) {
        if (!Files.isRegularFile(file)) {
            return;
        }
        if (!normalizedExtensions.isEmpty()) {
            String lower = file.getFileName().toString().toLowerCase(Locale.ROOT);
            boolean matched = normalizedExtensions.stream().anyMatch(lower::endsWith);
            if (!matched) {
                return;
            }
        }
        fire(file.toString());
    }

    @Override
    public void close() throws Exception {
        AutoCloseable current = registration;
        registration = null;
        if (current != null) {
            current.close();
        }
    }

    private static AutoCloseable register(Path directory, Consumer<Path> listener) throws IOException {
        synchronized (POOL_LOCK) {
            if (sharedWatcher == null) {
                sharedWatcher = new SharedWatcher();
            }
            var pool = sharedWatcher;
            var handle = pool.add(directory, listener);
            return () -> {
                synchronized (POOL_LOCK) {
                    handle.close();
                    if (sharedWatcher != null && sharedWatcher.isEmpty()) {
                        sharedWatcher.close();
                        sharedWatcher = null;
                    }
                }
            };
        }
    }

    private static final class SharedWatcher {
        private final WatchService watch;
        private final Thread thread;
        private final Map<Path, CopyOnWriteArrayList<Consumer<Path>>> listenersByDir = new ConcurrentHashMap<>();
        private final Map<Path, WatchKey> keysByDir = new HashMap<>();

        SharedWatcher() throws IOException {
            this.watch = FileSystems.getDefault().newWatchService();
            this.thread = Thread.ofPlatform().name("trigger-directory-watch").start(this::runLoop);
        }

        synchronized AutoCloseable add(Path directory, Consumer<Path> listener) throws IOException {
            var listeners = listenersByDir.computeIfAbsent(directory, ignored -> new CopyOnWriteArrayList<>());
            if (!keysByDir.containsKey(directory)) {
                WatchKey key = directory.register(watch, StandardWatchEventKinds.ENTRY_CREATE);
                keysByDir.put(directory, key);
            }
            listeners.add(listener);
            return () -> {
                synchronized (SharedWatcher.this) {
                    listeners.remove(listener);
                    if (listeners.isEmpty()) {
                        listenersByDir.remove(directory);
                        WatchKey key = keysByDir.remove(directory);
                        if (key != null) {
                            key.cancel();
                        }
                    }
                }
            };
        }

        synchronized boolean isEmpty() {
            return listenersByDir.isEmpty();
        }

        private void runLoop() {
            try {
                while (!Thread.currentThread().isInterrupted()) {
                    WatchKey key = watch.take();
                    Path dir = (Path) key.watchable();
                    var listeners = listenersByDir.get(dir);
                    for (var event : key.pollEvents()) {
                        if (Thread.currentThread().isInterrupted()) {
                            return;
                        }
                        if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                            logger.warning("Directory trigger watch overflowed in " + dir);
                        } else if (event.context() instanceof Path name && listeners != null) {
                            Path full = dir.resolve(name);
                            for (var listener : listeners) {
                                try {
                                    listener.accept(full);
                                } catch (RuntimeException failure) {
                                    logger.log(Level.WARNING, "Directory trigger failed for " + full, failure);
                                }
                            }
                        }
                    }
                    if (!key.reset()) {
                        synchronized (this) {
                            keysByDir.remove(dir);
                        }
                    }
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (ClosedWatchServiceException stopped) {
                // Watcher closed cleanly.
            }
        }

        void close() {
            thread.interrupt();
            try {
                watch.close();
            } catch (IOException ignored) {
                // Best-effort cleanup.
            }
            boolean interrupted = false;
            while (thread.isAlive()) {
                try {
                    thread.join();
                } catch (InterruptedException caught) {
                    interrupted = true;
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
