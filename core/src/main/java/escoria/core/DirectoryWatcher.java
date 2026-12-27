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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Shared per-{@link Core} filesystem watcher backing all enabled {@link DirectoryTrigger}s.
 *
 * <p>Lazily creates a {@link WatchService} and a single platform thread ({@code directory-trigger-watcher})
 * only while at least one {@link DirectoryTrigger} is registered, reference-counting {@link WatchKey}
 * registrations per normalized directory path.
 */
final class DirectoryWatcher implements AutoCloseable {

    private static final Logger logger = Logger.getLogger(DirectoryWatcher.class.getName());

    private static final class WatchedDirectory {
        final Path directory;
        final WatchKey key;
        final Set<DirectoryTrigger> triggers = new LinkedHashSet<>();

        WatchedDirectory(Path directory, WatchKey key) {
            this.directory = directory;
            this.key = key;
        }
    }

    private final Object lock = new Object();
    private final Map<Path, WatchedDirectory> entriesByDir = new LinkedHashMap<>();
    private final Map<WatchKey, WatchedDirectory> entriesByKey = new HashMap<>();

    private WatchService watchService;
    private Thread watcherThread;
    private boolean closed;

    void register(Path directory, DirectoryTrigger trigger) throws IOException {
        Path normalized = directory.toAbsolutePath().normalize();
        WatchService staleService = null;
        Thread staleThread = null;
        Throwable registerFailure = null;

        synchronized (lock) {
            if (closed) {
                throw new IllegalStateException("DirectoryWatcher is closed");
            }

            if (watchService == null) {
                WatchService created = normalized.getFileSystem().newWatchService();
                WatchService current = created;
                Thread thread = Thread.ofPlatform()
                    .name("directory-trigger-watcher")
                    .start(() -> watchLoop(current));
                watchService = created;
                watcherThread = thread;
            }

            try {
                WatchedDirectory entry = entriesByDir.get(normalized);
                if (entry == null) {
                    WatchKey key = normalized.register(watchService, StandardWatchEventKinds.ENTRY_CREATE);
                    entry = new WatchedDirectory(normalized, key);
                    entriesByDir.put(normalized, entry);
                    entriesByKey.put(key, entry);
                }
                entry.triggers.add(trigger);
            } catch (IOException | RuntimeException | Error failure) {
                if (entriesByDir.isEmpty()) {
                    staleService = watchService;
                    staleThread = watcherThread;
                    watchService = null;
                    watcherThread = null;
                }
                registerFailure = failure;
            }
        }

        if (staleService != null) {
            stopResources(staleService, staleThread);
        }
        if (registerFailure != null) {
            if (registerFailure instanceof IOException io) {
                throw io;
            }
            if (registerFailure instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw (Error) registerFailure;
        }
    }

    void unregister(Path directory, DirectoryTrigger trigger) {
        Path normalized = directory.toAbsolutePath().normalize();
        WatchService serviceToStop = null;
        Thread threadToStop = null;

        synchronized (lock) {
            WatchedDirectory entry = entriesByDir.get(normalized);
            if (entry == null) {
                return;
            }
            entry.triggers.remove(trigger);
            if (entry.triggers.isEmpty()) {
                entriesByDir.remove(normalized);
                entriesByKey.remove(entry.key);
                entry.key.cancel();
            }
            if (entriesByDir.isEmpty() && watchService != null) {
                serviceToStop = watchService;
                threadToStop = watcherThread;
                watchService = null;
                watcherThread = null;
            }
        }

        if (serviceToStop != null) {
            stopResources(serviceToStop, threadToStop);
        }
    }

    boolean isWatching() {
        synchronized (lock) {
            return watchService != null && watcherThread != null && watcherThread.isAlive();
        }
    }

    @Override
    public void close() {
        WatchService serviceToStop;
        Thread threadToStop;

        synchronized (lock) {
            closed = true;
            for (WatchedDirectory entry : entriesByDir.values()) {
                entry.key.cancel();
            }
            entriesByDir.clear();
            entriesByKey.clear();
            serviceToStop = watchService;
            threadToStop = watcherThread;
            watchService = null;
            watcherThread = null;
        }

        if (serviceToStop != null) {
            stopResources(serviceToStop, threadToStop);
        }
    }

    private void watchLoop(WatchService service) {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                WatchKey key = service.take();

                Path directory;
                List<DirectoryTrigger> snapshot;
                synchronized (lock) {
                    if (watchService != service) {
                        key.cancel();
                        break;
                    }
                    WatchedDirectory entry = entriesByKey.get(key);
                    if (entry == null) {
                        key.pollEvents();
                        key.reset();
                        continue;
                    }
                    directory = entry.directory;
                    snapshot = List.copyOf(entry.triggers);
                }

                for (WatchEvent<?> event : key.pollEvents()) {
                    if (Thread.currentThread().isInterrupted()) {
                        break;
                    }
                    if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                        logger.warning("Directory watcher overflow observed in " + directory);
                    } else if (event.context() instanceof Path relativeName) {
                        Path file = directory.resolve(relativeName);
                        if (Files.isRegularFile(file)) {
                            for (DirectoryTrigger trigger : snapshot) {
                                try {
                                    trigger.onFileCreated(file);
                                } catch (Throwable failure) {
                                    logger.log(
                                        Level.WARNING,
                                        "DirectoryTrigger '" + trigger.getName() + "' failed for " + file,
                                        failure
                                    );
                                }
                            }
                        }
                    }
                }

                boolean valid = key.reset();
                if (!valid) {
                    WatchService serviceToClose = null;
                    synchronized (lock) {
                        WatchedDirectory removed = entriesByKey.remove(key);
                        if (removed != null) {
                            entriesByDir.remove(removed.directory);
                        }
                        if (watchService == service && entriesByDir.isEmpty()) {
                            serviceToClose = watchService;
                            watchService = null;
                            watcherThread = null;
                        }
                    }
                    if (serviceToClose != null) {
                        try {
                            serviceToClose.close();
                        } catch (IOException ignored) {
                            // Best-effort cleanup when last watched directory disappears.
                        }
                        break;
                    }
                }
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (ClosedWatchServiceException stopped) {
            // Normal shutdown when WatchService is closed.
        }
    }

    private static void stopResources(WatchService service, Thread thread) {
        if (thread != null && Thread.currentThread() != thread) {
            thread.interrupt();
        }
        try {
            service.close();
        } catch (IOException failure) {
            logger.log(Level.WARNING, "Cannot close DirectoryWatcher service", failure);
        }
        if (thread != null && Thread.currentThread() != thread) {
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
