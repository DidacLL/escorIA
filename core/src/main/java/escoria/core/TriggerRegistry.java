package escoria.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import escoria.protocol.DeclaredEvent;

/**
 * Pure-Java registry for Core's persisted {@link Trigger} instances and named event bus.
 *
 * <p>Keeps JSON and wire DTO concerns strictly out of Core: {@link Database} handles persistence
 * serialization and {@link CoreEndpoints} handles wire conversion. Each concrete {@link Trigger}
 * subclass owns its own OS listener lifecycle.
 */
final class TriggerRegistry implements AutoCloseable {

    private static final Logger logger = Logger.getLogger(TriggerRegistry.class.getName());

    static final String EVENT_CORE_STARTUP = "core.startup";
    static final String EVENT_CORE_SHUTDOWN = "core.shutdown";
    static final String EVENT_RUN_FINISHED = "core.run.finished";

    private final Core core;
    private final Map<UUID, Trigger> triggers = new LinkedHashMap<>();
    private final Map<String, CopyOnWriteArrayList<Consumer<Object>>> eventListeners = new ConcurrentHashMap<>();
    private boolean open;

    TriggerRegistry(Core core) {
        this.core = Objects.requireNonNull(core, "core");
    }

    /** Declares built-in Core lifecycle events, restores persisted triggers, and activates enabled ones. */
    synchronized void start() {
        open = true;
        var db = core.getDatabase();
        db.declareEvent(EVENT_CORE_STARTUP, "Fired once when Core finishes starting.");
        db.declareEvent(EVENT_CORE_SHUTDOWN, "Fired when Core begins orderly shutdown.");
        db.declareEvent(EVENT_RUN_FINISHED, "Fired when a Run completes.");

        for (Database.StoredTrigger stored : db.getStoredTriggers()) {
            try {
                Trigger trigger = restore(stored);
                triggers.put(trigger.getId(), trigger);
                if (trigger.isEnabled()) {
                    try {
                        trigger.start();
                    } catch (Exception failure) {
                        trigger.setEnabled(false);
                        safeClose(trigger);
                        logger.log(Level.WARNING, "Cannot activate trigger " + trigger.getName(), failure);
                    }
                }
            } catch (RuntimeException failure) {
                logger.log(Level.WARNING, "Skipping trigger " + stored.id() + " (" + stored.name() + ")", failure);
            }
        }
    }

    /** Returns all registered triggers ordered by name. */
    synchronized List<Trigger> getTriggers() {
        return triggers.values().stream()
            .sorted(Comparator.comparing(Trigger::getName).thenComparing(Trigger::getId))
            .toList();
    }

    /** Persists a trigger in SQLite and activates or deactivates it live immediately. */
    synchronized Trigger save(Trigger trigger) {
        Objects.requireNonNull(trigger, "trigger");
        if (trigger.getName().isBlank()) {
            throw new IllegalArgumentException("Trigger name must not be blank.");
        }
        if (!core.getOperations().containsKey(trigger.getOperationClass().getName())) {
            throw new IllegalArgumentException("Unknown Operation: " + trigger.getOperationClass().getName());
        }

        Trigger previous = triggers.remove(trigger.getId());
        if (previous != null) {
            previous.setEnabled(false);
            safeClose(previous);
        }

        core.getDatabase().saveTrigger(trigger);
        triggers.put(trigger.getId(), trigger);

        if (open && trigger.isEnabled()) {
            try {
                trigger.start();
            } catch (Exception failure) {
                trigger.setEnabled(false);
                safeClose(trigger);
                throw new IllegalStateException("Cannot activate trigger " + trigger.getName(), failure);
            }
        }
        return trigger;
    }

    /** Enables or disables an existing trigger live without restarting Core. */
    synchronized void setEnabled(UUID id, boolean enabled) {
        Objects.requireNonNull(id, "id");
        Trigger existing = triggers.get(id);
        if (existing == null) {
            throw new IllegalArgumentException("Unknown trigger: " + id);
        }
        core.getDatabase().setTriggerEnabled(id, enabled);
        if (existing.isEnabled() == enabled) {
            return;
        }
        if (!enabled) {
            existing.setEnabled(false);
            safeClose(existing);
            return;
        }
        existing.setEnabled(true);
        if (open) {
            try {
                existing.start();
            } catch (Exception failure) {
                existing.setEnabled(false);
                safeClose(existing);
                throw new IllegalStateException("Cannot activate trigger " + existing.getName(), failure);
            }
        }
    }

    /** Deactivates (if active) and deletes a persisted trigger. */
    synchronized void delete(UUID id) {
        Objects.requireNonNull(id, "id");
        Trigger existing = triggers.remove(id);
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

    /** Subscribes an {@link EventTrigger} listener to {@code eventName}. */
    AutoCloseable addEventListener(String eventName, Consumer<Object> listener) {
        var list = eventListeners.computeIfAbsent(eventName, ignored -> new CopyOnWriteArrayList<>());
        list.add(listener);
        return () -> {
            list.remove(listener);
            eventListeners.computeIfPresent(eventName, (k, v) -> v.isEmpty() ? null : v);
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

    @Override
    public synchronized void close() {
        open = false;
        for (Trigger trigger : new ArrayList<>(triggers.values())) {
            trigger.setEnabled(false);
            safeClose(trigger);
        }
        triggers.clear();
        eventListeners.clear();
    }

    private Trigger restore(Database.StoredTrigger stored) {
        Core.OperationInfo opInfo = core.getOperations().get(stored.operationClass());
        if (opInfo == null) {
            throw new IllegalArgumentException("Unknown Operation: " + stored.operationClass());
        }
        Class<? extends Trigger> triggerClass = Trigger.resolveClass(stored.triggerClass());
        Class<?> configType = Trigger.configTypeOf(triggerClass);
        var db = core.getDatabase();
        Object config = configType == null ? null : db.decodeJson(stored.configJson(), configType);
        Object input = db.decodeJson(stored.inputJson(), opInfo.inputType());
        return Trigger.instantiate(
            triggerClass, core, stored.id(), stored.name(), config, opInfo.type(), input, stored.enabled()
        );
    }

    private static void safeClose(Trigger trigger) {
        try {
            trigger.close();
        } catch (Exception failure) {
            logger.log(Level.WARNING, "Cannot close trigger " + trigger.getId(), failure);
        }
    }
}
