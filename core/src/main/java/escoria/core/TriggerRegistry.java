package escoria.core;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import escoria.protocol.DeclaredEvent;

/**
 * Pure-Java registry for Core's persisted {@link Trigger} instances, named event bus, and
 * instance-scoped lazy OS observer pools (no static global state).
 *
 * <p>Keeps JSON and wire DTO concerns strictly out of Core: {@link Database} handles persistence
 * serialization and {@link CoreEndpoints} handles wire conversion.
 */
final class TriggerRegistry implements AutoCloseable {

    private static final Logger logger = Logger.getLogger(TriggerRegistry.class.getName());

    static final String EVENT_CORE_STARTUP = "core.startup";
    static final String EVENT_CORE_SHUTDOWN = "core.shutdown";
    static final String EVENT_RUN_FINISHED = "core.run.finished";

    private final Core core;
    private final Map<UUID, Trigger<?>> triggers = new LinkedHashMap<>();
    private final Map<String, CopyOnWriteArrayList<Consumer<Object>>> eventListeners = new ConcurrentHashMap<>();

    // Instance-scoped lazy pools (created only when an enabled trigger needs them; closed in close()).
    private final Object poolLock = new Object();
    private DirectoryWatchPool directoryPool;
    private ScheduledExecutorService scheduler;
    private int scheduleCount;
    private WindowsHotkeys hotkeyLoop;

    private volatile boolean open;

    TriggerRegistry(Core core) {
        this.core = Objects.requireNonNull(core, "core");
    }

    /** Declares built-in Core lifecycle events, restores persisted triggers, and activates enabled ones. */
    synchronized void start() {
        open = true;
        var db = core.getDatabase();
        db.declareEvents(List.of(
            new DeclaredEvent(EVENT_CORE_STARTUP, "Fired once when Core finishes starting."),
            new DeclaredEvent(EVENT_CORE_SHUTDOWN, "Fired when Core begins orderly shutdown."),
            new DeclaredEvent(EVENT_RUN_FINISHED, "Fired when a Run completes.")
        ));

        for (Database.StoredTrigger stored : db.getStoredTriggers()) {
            try {
                Trigger<?> trigger = restore(stored);
                triggers.put(trigger.getId(), trigger);
                if (trigger.isEnabled()) {
                    try {
                        trigger.start(this);
                    } catch (Exception failure) {
                        trigger.setEnabled(false);
                        safeClose(trigger);
                        db.setTriggerEnabled(trigger.getId(), false);
                        logger.log(Level.WARNING, "Disabled trigger after startup activation failure: "
                            + trigger.getName(), failure);
                    }
                }
            } catch (RuntimeException failure) {
                logger.log(Level.WARNING, "Skipping trigger " + stored.id() + " (" + stored.name() + ")", failure);
            }
        }
    }

    /** Returns all active/loaded triggers ordered by name. */
    synchronized List<Trigger<?>> getTriggers() {
        return triggers.values().stream()
            .sorted(Comparator.<Trigger<?>, String>comparing(Trigger::getName).thenComparing(Trigger::getId))
            .toList();
    }

    /**
     * Validates, activates (when enabled), and persists a trigger atomically so SQLite and memory
     * never diverge on activation failure.
     */
    synchronized Trigger<?> save(Trigger<?> trigger) {
        Objects.requireNonNull(trigger, "trigger");
        validateBinding(trigger);

        Trigger<?> previous = triggers.get(trigger.getId());
        boolean previousWasEnabled = previous != null && previous.isEnabled();
        if (previous != null) {
            previous.setEnabled(false);
            safeClose(previous);
        }

        if (open && trigger.isEnabled()) {
            try {
                trigger.start(this);
            } catch (Exception failure) {
                trigger.setEnabled(false);
                safeClose(trigger);
                restorePrevious(previous, previousWasEnabled, failure);
                throw new IllegalStateException("Cannot activate trigger " + trigger.getName(), failure);
            }
        }

        try {
            core.getDatabase().saveTrigger(trigger);
        } catch (RuntimeException failure) {
            if (trigger.isEnabled()) {
                trigger.setEnabled(false);
                safeClose(trigger);
            }
            restorePrevious(previous, previousWasEnabled, failure);
            throw failure;
        }
        triggers.put(trigger.getId(), trigger);
        return trigger;
    }

    private void restorePrevious(Trigger<?> previous, boolean previousWasEnabled, Throwable primary) {
        if (previous == null || !previousWasEnabled) {
            return;
        }
        previous.setEnabled(true);
        try {
            previous.start(this);
        } catch (Exception restoreFailure) {
            previous.setEnabled(false);
            safeClose(previous);
            try {
                core.getDatabase().setTriggerEnabled(previous.getId(), false);
            } catch (RuntimeException dbFailure) {
                primary.addSuppressed(dbFailure);
            }
            primary.addSuppressed(restoreFailure);
        }
    }

    /** Enables or disables an existing trigger live, activating before updating SQLite. */
    synchronized void setEnabled(UUID id, boolean enabled) {
        Objects.requireNonNull(id, "id");
        Trigger<?> existing = triggers.get(id);
        if (existing == null) {
            throw new IllegalArgumentException("Unknown trigger: " + id);
        }
        if (existing.isEnabled() == enabled) {
            return;
        }
        if (!enabled) {
            existing.setEnabled(false);
            safeClose(existing);
            core.getDatabase().setTriggerEnabled(id, false);
            return;
        }
        existing.setEnabled(true);
        if (open) {
            try {
                existing.start(this);
            } catch (Exception failure) {
                existing.setEnabled(false);
                safeClose(existing);
                throw new IllegalStateException("Cannot activate trigger " + existing.getName(), failure);
            }
        }
        try {
            core.getDatabase().setTriggerEnabled(id, true);
        } catch (RuntimeException failure) {
            existing.setEnabled(false);
            safeClose(existing);
            throw failure;
        }
    }

    /** Deactivates (if active) and deletes a persisted trigger (including orphaned SQLite rows). */
    synchronized void delete(UUID id) {
        Objects.requireNonNull(id, "id");
        Trigger<?> existing = triggers.remove(id);
        if (existing != null) {
            existing.setEnabled(false);
            safeClose(existing);
        }
        core.getDatabase().deleteTrigger(id);
    }

    /** Declares or updates a named event in SQLite. */
    void declareEvent(String name, String description) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Event name must not be blank.");
        }
        core.getDatabase().declareEvent(name.strip(), description == null ? "" : description.strip());
    }

    /** Returns all declared event names. */
    List<DeclaredEvent> getEvents() {
        return core.getDatabase().getDeclaredEvents();
    }

    /** Atomically subscribes an {@link EventTrigger} listener to {@code eventName}. */
    AutoCloseable addEventListener(String eventName, Consumer<Object> listener) {
        eventListeners.compute(eventName, (key, existing) -> {
            var list = existing == null ? new CopyOnWriteArrayList<Consumer<Object>>() : existing;
            list.add(listener);
            return list;
        });
        var closed = new AtomicBoolean();
        return () -> {
            if (closed.compareAndSet(false, true)) {
                eventListeners.computeIfPresent(eventName, (key, list) -> {
                    list.remove(listener);
                    return list.isEmpty() ? null : list;
                });
            }
        };
    }

    /** Emits a named event, notifying every subscribed {@link EventTrigger}. */
    void emit(String eventName, Object payload) {
        if (eventName == null || eventName.isBlank()) {
            return;
        }
        var listeners = eventListeners.get(eventName.strip());
        if (listeners == null || listeners.isEmpty()) {
            return;
        }
        for (var listener : listeners) {
            try {
                listener.accept(payload);
            } catch (RuntimeException failure) {
                logger.log(Level.WARNING, "Event trigger failed for " + eventName, failure);
            }
        }
    }

    boolean hasEventListeners(String eventName) {
        var listeners = eventListeners.get(eventName);
        return listeners != null && !listeners.isEmpty();
    }

    // --- Instance-scoped lazy OS listener pools ---

    AutoCloseable registerDirectoryWatch(Path directory, Consumer<Path> onFileCreated) throws IOException {
        synchronized (poolLock) {
            if (directoryPool == null) {
                directoryPool = new DirectoryWatchPool();
            }
            var pool = directoryPool;
            AutoCloseable inner;
            try {
                inner = pool.add(directory, onFileCreated);
            } catch (IOException | RuntimeException failure) {
                if (pool.isEmpty()) {
                    pool.close();
                    directoryPool = null;
                }
                throw failure;
            }
            var closed = new AtomicBoolean();
            return () -> {
                if (!closed.compareAndSet(false, true)) {
                    return;
                }
                synchronized (poolLock) {
                    inner.close();
                    if (directoryPool == pool && pool.isEmpty()) {
                        pool.close();
                        directoryPool = null;
                    }
                }
            };
        }
    }

    AutoCloseable registerSchedule(long initialDelaySeconds, long intervalSeconds, Runnable action) {
        synchronized (poolLock) {
            if (scheduler == null) {
                scheduler = Executors.newSingleThreadScheduledExecutor(runnable ->
                    Thread.ofPlatform().name("trigger-scheduler").daemon(true).unstarted(runnable)
                );
            }
            var currentScheduler = scheduler;
            ScheduledFuture<?> future;
            try {
                future = currentScheduler.scheduleAtFixedRate(() -> {
                    try {
                        action.run();
                    } catch (RuntimeException failure) {
                        logger.log(Level.WARNING, "Scheduled trigger execution failed", failure);
                    }
                }, initialDelaySeconds, intervalSeconds, TimeUnit.SECONDS);
            } catch (RuntimeException failure) {
                if (scheduleCount == 0) {
                    currentScheduler.shutdownNow();
                    scheduler = null;
                }
                throw failure;
            }
            scheduleCount++;
            var closed = new AtomicBoolean();
            return () -> {
                if (!closed.compareAndSet(false, true)) {
                    return;
                }
                future.cancel(false);
                synchronized (poolLock) {
                    scheduleCount = Math.max(0, scheduleCount - 1);
                    if (scheduleCount == 0 && scheduler == currentScheduler) {
                        currentScheduler.shutdownNow();
                        scheduler = null;
                    }
                }
            };
        }
    }

    AutoCloseable registerHotkey(HotkeyTrigger.ParsedShortcut shortcut, Runnable onPressed) throws IOException {
        synchronized (poolLock) {
            if (hotkeyLoop == null) {
                hotkeyLoop = new WindowsHotkeys();
            }
            var loop = hotkeyLoop;
            AutoCloseable inner;
            try {
                inner = loop.register(shortcut, onPressed);
            } catch (IOException | RuntimeException failure) {
                if (loop.isEmpty()) {
                    loop.close();
                    hotkeyLoop = null;
                }
                throw failure;
            }
            var closed = new AtomicBoolean();
            return () -> {
                if (!closed.compareAndSet(false, true)) {
                    return;
                }
                synchronized (poolLock) {
                    inner.close();
                    if (hotkeyLoop == loop && loop.isEmpty()) {
                        loop.close();
                        hotkeyLoop = null;
                    }
                }
            };
        }
    }

    @Override
    public synchronized void close() {
        open = false;
        for (Trigger<?> trigger : new ArrayList<>(triggers.values())) {
            trigger.setEnabled(false);
            safeClose(trigger);
        }
        triggers.clear();
        eventListeners.clear();

        synchronized (poolLock) {
            if (directoryPool != null) {
                directoryPool.close();
                directoryPool = null;
            }
            if (scheduler != null) {
                scheduler.shutdownNow();
                scheduler = null;
                scheduleCount = 0;
            }
            if (hotkeyLoop != null) {
                hotkeyLoop.close();
                hotkeyLoop = null;
            }
        }
    }

    private void validateBinding(Trigger<?> trigger) {
        Core.OperationInfo opInfo = core.getOperations().get(trigger.getOperationClass().getName());
        if (opInfo == null) {
            throw new IllegalArgumentException("Unknown Operation: " + trigger.getOperationClass().getName());
        }
        if (trigger.getInput() != null && !opInfo.inputType().isInstance(trigger.getInput())) {
            throw new IllegalArgumentException(
                "Trigger input of type " + trigger.getInput().getClass().getName()
                    + " does not match Operation input type " + opInfo.inputType().getName()
            );
        }
    }

    private Trigger<?> restore(Database.StoredTrigger stored) {
        Core.OperationInfo opInfo = core.getOperations().get(stored.operationClass());
        if (opInfo == null) {
            throw new IllegalArgumentException("Unknown Operation: " + stored.operationClass());
        }
        Core.TriggerInfo triggerInfo = core.getTriggerTypes().get(stored.triggerClass());
        if (triggerInfo == null) {
            throw new IllegalArgumentException("Unknown Trigger class: " + stored.triggerClass());
        }
        var db = core.getDatabase();
        Object config = triggerInfo.configType() == Void.class
            ? null
            : db.decodeJson(stored.configJson(), triggerInfo.configType());
        Object input = db.decodeJson(stored.inputJson(), opInfo.inputType());
        var binding = new Trigger.Binding(
            stored.id(), stored.name(), opInfo.type(), input, stored.enabled()
        );
        return construct(triggerInfo, binding, config);
    }

    Trigger<?> construct(Core.TriggerInfo info, Trigger.Binding binding, Object config) {
        try {
            return info.type()
                .getConstructor(Core.class, Trigger.Binding.class, info.configType())
                .newInstance(core, binding, config);
        } catch (java.lang.reflect.InvocationTargetException wrapped) {
            if (wrapped.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalArgumentException("Cannot construct Trigger " + info.type().getName(), wrapped.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalArgumentException("Cannot construct Trigger " + info.type().getName(), failure);
        }
    }

    private static void safeClose(Trigger<?> trigger) {
        try {
            trigger.close();
        } catch (Exception failure) {
            logger.log(Level.WARNING, "Cannot close trigger " + trigger.getId(), failure);
        }
    }

    // --- Shared WatchService pool (one daemon platform thread per Core instance) ---

    private static final class DirectoryWatchPool {
        private final WatchService watch;
        private final Thread thread;
        private final Map<Path, CopyOnWriteArrayList<Consumer<Path>>> listenersByDir = new ConcurrentHashMap<>();
        private final Map<Path, WatchKey> keysByDir = new HashMap<>();

        DirectoryWatchPool() throws IOException {
            this.watch = FileSystems.getDefault().newWatchService();
            this.thread = Thread.ofPlatform().name("trigger-directory-watch").daemon(true).start(this::runLoop);
        }

        synchronized AutoCloseable add(Path directory, Consumer<Path> listener) throws IOException {
            // Register with the OS BEFORE mutating listenersByDir so a failed register leaves isEmpty() true.
            if (!keysByDir.containsKey(directory)) {
                WatchKey key = directory.register(watch, StandardWatchEventKinds.ENTRY_CREATE);
                keysByDir.put(directory, key);
            }
            var listeners = listenersByDir.computeIfAbsent(directory, ignored -> new CopyOnWriteArrayList<>());
            listeners.add(listener);
            var closed = new AtomicBoolean();
            return () -> {
                if (!closed.compareAndSet(false, true)) {
                    return;
                }
                synchronized (DirectoryWatchPool.this) {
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
                        logger.warning("Watched directory is no longer valid: " + dir);
                        synchronized (this) {
                            keysByDir.remove(dir);
                            listenersByDir.remove(dir);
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
            long deadline = System.currentTimeMillis() + 3000L;
            while (thread.isAlive() && System.currentTimeMillis() < deadline) {
                try {
                    thread.join(250);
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
