package escoria.core;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Shared per-Core filesystem watcher. The WatchService and its daemon thread exist only while
 * registrations require them. Removing a binding never waits for a user Operation constructor.
 */
final class DirectoryWatcher implements AutoCloseable {

    private static final Logger logger = Logger.getLogger(DirectoryWatcher.class.getName());

    private static final class Registration {
        final DirectoryTrigger trigger;
        volatile boolean active = true;

        Registration(DirectoryTrigger trigger) {
            this.trigger = trigger;
        }
    }

    private static final class WatchedDirectory {
        final Path directory;
        final WatchKey key;
        final Map<DirectoryTrigger, Registration> triggers = new LinkedHashMap<>();

        WatchedDirectory(Path directory, WatchKey key) {
            this.directory = directory;
            this.key = key;
        }
    }

    private final Object lock = new Object();
    private final Map<Path, WatchedDirectory> entriesByDir = new LinkedHashMap<>();
    private final Map<WatchKey, WatchedDirectory> entriesByKey = new HashMap<>();

    private final Consumer<DirectoryTrigger> onWatchLost;

    private WatchService watchService;
    private Thread watcherThread;
    private boolean closed;

    DirectoryWatcher(Consumer<DirectoryTrigger> onWatchLost) {
        this.onWatchLost = onWatchLost;
    }

    boolean isRegistered(DirectoryTrigger trigger) {
        synchronized (lock) {
            var entry = entriesByDir.get(trigger.getDirectory());
            return entry != null && entry.triggers.containsKey(trigger);
        }
    }

    void register(Path directory, DirectoryTrigger trigger) throws IOException {
        Path normalized = directory.toAbsolutePath().normalize();
        synchronized (lock) {
            if (closed) {
                throw new IllegalStateException("DirectoryWatcher is closed");
            }
            boolean first = watchService == null;
            if (first) {
                watchService = normalized.getFileSystem().newWatchService();
            }
            try {
                WatchedDirectory entry = entriesByDir.get(normalized);
                if (entry == null || !entry.key.isValid()) {
                    WatchKey key = normalized.register(watchService, StandardWatchEventKinds.ENTRY_CREATE);
                    WatchedDirectory registered = new WatchedDirectory(normalized, key);
                    if (entry != null) {
                        entriesByKey.remove(entry.key);
                        registered.triggers.putAll(entry.triggers);
                    }
                    entry = registered;
                    entriesByDir.put(normalized, entry);
                    entriesByKey.put(key, entry);
                }
                entry.triggers.putIfAbsent(trigger, new Registration(trigger));
                if (first) {
                    WatchService service = watchService;
                    watcherThread = Thread.ofPlatform().daemon().name("directory-trigger-watcher")
                        .start(() -> watchLoop(service));
                }
            } catch (IOException | RuntimeException | Error failure) {
                if (first) {
                    clearRegistrations();
                    stopIfIdle();
                }
                throw failure;
            }
        }
    }

    void unregister(Path directory, DirectoryTrigger trigger) {
        synchronized (lock) {
            WatchedDirectory entry = entriesByDir.get(directory.toAbsolutePath().normalize());
            if (entry != null) {
                Registration removed = entry.triggers.remove(trigger);
                if (removed != null) {
                    removed.active = false;
                }
                if (entry.triggers.isEmpty()) {
                    entriesByDir.remove(entry.directory);
                    entriesByKey.remove(entry.key);
                    entry.key.cancel();
                }
            }
            stopIfIdle();
        }
    }

    boolean isWatching() {
        synchronized (lock) {
            return !entriesByDir.isEmpty() && watcherThread != null && watcherThread.isAlive();
        }
    }

    @Override
    public void close() {
        synchronized (lock) {
            closed = true;
            clearRegistrations();
            stopIfIdle();
        }
    }

    private void clearRegistrations() {
        for (WatchedDirectory entry : entriesByDir.values()) {
            entry.triggers.values().forEach(registration -> registration.active = false);
            entry.key.cancel();
        }
        entriesByDir.clear();
        entriesByKey.clear();
    }

    // The caller holds lock; closing a WatchService wakes its blocked reader without waiting
    // for a listener callback or retaining a worker when there is no directory left.
    private void stopIfIdle() {
        if (entriesByDir.isEmpty() && watchService != null) {
            WatchService service = watchService;
            watchService = null;
            watcherThread = null;
            try {
                service.close();
            } catch (IOException failure) {
                logger.log(Level.WARNING, "Cannot close DirectoryWatcher service", failure);
            }
        }
    }

    private void watchLoop(WatchService service) {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                WatchKey key = service.take();

                Path directory;
                List<Registration> snapshot;
                synchronized (lock) {
                    if (watchService != service) {
                        return;
                    }
                    WatchedDirectory entry = entriesByKey.get(key);
                    if (entry == null) {
                        key.pollEvents();
                        key.reset();
                        continue;
                    }
                    directory = entry.directory;
                    snapshot = List.copyOf(entry.triggers.values());
                }

                for (WatchEvent<?> event : key.pollEvents()) {
                    if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                        logger.warning("Directory watcher overflow observed in " + directory);
                    } else if (event.context() instanceof Path relativeName) {
                        Path file = directory.resolve(relativeName);
                        if (Files.isRegularFile(file)) {
                            for (Registration registration : snapshot) {
                                if (registration.active) {
                                    try {
                                        registration.trigger.onFileCreated(file);
                                    } catch (RuntimeException failure) {
                                        logger.log(Level.WARNING, "DirectoryTrigger '"
                                            + registration.trigger.getName() + "' failed for " + file, failure);
                                    }
                                }
                            }
                        }
                    }
                }

                if (!key.reset()) {
                    WatchedDirectory removed;
                    synchronized (lock) {
                        removed = entriesByKey.remove(key);
                        if (removed != null) {
                            entriesByDir.remove(removed.directory);
                            stopIfIdle();
                        }
                    }
                    // Registry changes can register a watcher; notify outside the watcher lock.
                    if (removed != null) {
                        logger.warning("Directory is no longer watchable: " + removed.directory);
                        removed.triggers.keySet().forEach(onWatchLost);
                    }
                }
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (ClosedWatchServiceException stopped) {
            // Normal shutdown when the service is closed.
        } finally {
            synchronized (lock) {
                if (watchService == service) {
                    clearRegistrations();
                    stopIfIdle();
                }
            }
        }
    }
}
