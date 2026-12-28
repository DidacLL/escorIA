package escoria.core;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Coordinates lifecycle, persistence, active-event indexing, and atomic enable/update rollback
 * for all {@link Trigger} instances owned by a {@link Core}.
 */
final class TriggerRegistry implements AutoCloseable {

    private static final Logger logger = Logger.getLogger(TriggerRegistry.class.getName());

    private final Core core;
    private final DirectoryWatcher directoryWatcher = new DirectoryWatcher();
    private final DesktopTriggerMonitor desktopTriggerMonitor = DesktopTriggerMonitor.platformDefault();
    private ContextMenuRegistry contextMenuRegistry = ContextMenuRegistry.platformDefault();
    private final Map<UUID, Trigger> triggers = new LinkedHashMap<>();
    private final Map<String, Set<EventTrigger>> eventIndex = new LinkedHashMap<>();
    private ScheduledExecutorService scheduler;
    private int activeSchedules;
    private boolean closed;
    private int activeEmissions;

    TriggerRegistry(Core core) {
        this.core = core;
    }

    DirectoryWatcher getDirectoryWatcher() {
        return directoryWatcher;
    }

    DesktopTriggerMonitor getDesktopTriggerMonitor() {
        return desktopTriggerMonitor;
    }

    ContextMenuRegistry getContextMenuRegistry() {
        return contextMenuRegistry;
    }

    synchronized void setContextMenuRegistryForTests(ContextMenuRegistry customRegistry) {
        this.contextMenuRegistry = customRegistry;
    }

    synchronized ScheduledExecutorService acquireScheduler() {
        ensureOpen();
        if (scheduler == null || scheduler.isShutdown()) {
            scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread t = new Thread(runnable, "escoria-schedule-triggers");
                t.setDaemon(true);
                return t;
            });
        }
        activeSchedules++;
        return scheduler;
    }

    synchronized void releaseScheduler() {
        if (activeSchedules > 0) {
            activeSchedules--;
        }
        if (activeSchedules == 0 && scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    synchronized boolean isSchedulerRunning() {
        return scheduler != null && !scheduler.isShutdown();
    }

    synchronized void loadPersistedTriggers() {
        var operationTypes = core.getOperations();
        var triggerTypes = core.getTriggerTypes();
        var persisted = core.getDatabase().loadTriggers(
            opClass -> {
                var info = operationTypes.get(opClass);
                return info == null ? null : info.inputType();
            },
            trigClass -> {
                var info = triggerTypes.get(trigClass);
                return info == null ? null : info.configType();
            }
        );

        for (var saved : persisted) {
            if (!saved.decoded()) {
                disableUnavailable(saved);
                continue;
            }
            var triggerInfo = triggerTypes.get(saved.triggerClass());
            if (triggerInfo == null) {
                logger.log(
                    Level.WARNING,
                    "Unavailable Trigger " + saved.id() + " with unknown triggerClass: " + saved.triggerClass()
                );
                disableUnavailable(saved);
                continue;
            }
            var opInfo = operationTypes.get(saved.operationClass());
            if (opInfo == null) {
                logger.log(
                    Level.WARNING,
                    "Unavailable Trigger " + saved.id() + " with unknown operationClass: " + saved.operationClass()
                );
                disableUnavailable(saved);
                continue;
            }

            Trigger trigger;
            try {
                trigger = instantiate(
                    triggerInfo,
                    saved.id(),
                    saved.name(),
                    opInfo.type(),
                    saved.input(),
                    saved.enabled(),
                    saved.config()
                );
            } catch (RuntimeException failure) {
                logger.log(
                    Level.WARNING,
                    "Invalid persisted Trigger " + saved.id() + " (" + saved.name() + ")",
                    failure
                );
                disableUnavailable(saved);
                continue;
            }

            triggers.put(trigger.getId(), trigger);

            if (trigger.isEnabled()) {
                try {
                    trigger.onEnable();
                } catch (IOException | RuntimeException failure) {
                    logger.log(
                        Level.WARNING,
                        "Cannot enable persisted Trigger " + trigger.getId() + " (" + trigger.getName() + "); disabling",
                        failure
                    );
                    trigger.setEnabled(false);
                    safeDisable(trigger);
                    try {
                        core.getDatabase().setTriggerEnabled(trigger.getId(), false);
                    } catch (RuntimeException dbFailure) {
                        logger.log(Level.WARNING, "Cannot persist disabled state for Trigger " + trigger.getId(), dbFailure);
                    }
                }
            }
        }

        if (core.isDefaultRoot()) {
            var activeContextMenus = new HashSet<UUID>();
            for (Trigger trigger : triggers.values()) {
                if (trigger instanceof ContextMenuTrigger && trigger.isEnabled()) {
                    activeContextMenus.add(trigger.getId());
                }
            }
            try {
                contextMenuRegistry.reconcile(activeContextMenus);
            } catch (RuntimeException failure) {
                logger.log(Level.WARNING, "Could not reconcile OS context menu entries", failure);
            }
        }
    }

    private void disableUnavailable(Database.PersistedTrigger saved) {
        if (saved.enabled()) {
            try {
                core.getDatabase().setTriggerEnabled(saved.id(), false);
            } catch (RuntimeException failure) {
                logger.log(Level.WARNING, "Cannot persist disabled state for unavailable Trigger " + saved.id(), failure);
            }
        }
    }

    synchronized List<Trigger> list() {
        return List.copyOf(triggers.values());
    }

    synchronized Trigger get(UUID id) {
        return triggers.get(id);
    }

    synchronized Trigger create(
        String triggerClass,
        String name,
        String operationClass,
        Object input,
        Object config,
        boolean enabled
    ) {
        ensureOpen();
        var triggerInfo = requireTriggerType(triggerClass);
        var opInfo = requireOperation(operationClass);
        Object normalizedInput = normalizeInput(opInfo.inputType(), input);
        Object normalizedConfig = normalizeConfig(triggerInfo.configType(), config);

        UUID id = UUID.randomUUID();
        Trigger trigger = instantiate(
            triggerInfo,
            id,
            name,
            opInfo.type(),
            normalizedInput,
            enabled,
            normalizedConfig
        );

        core.getDatabase().saveTrigger(
            trigger.getId(),
            triggerInfo.type().getName(),
            trigger.getName(),
            opInfo.type().getName(),
            trigger.getInput(),
            trigger.getConfig(),
            enabled
        );
        triggers.put(id, trigger);

        if (enabled) {
            try {
                trigger.onEnable();
            } catch (IOException | RuntimeException | Error failure) {
                trigger.setEnabled(false);
                safeDisable(trigger);
                triggers.remove(id);
                try {
                    core.getDatabase().deleteTrigger(id);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw wrapEnableFailure(failure);
            }
        }

        return trigger;
    }

    synchronized Trigger update(
        UUID id,
        String name,
        String operationClass,
        Object input,
        Object config,
        boolean enabled
    ) {
        ensureOpen();
        if (id == null) {
            throw new IllegalArgumentException("Trigger id must not be null");
        }
        Trigger previous = triggers.get(id);
        String triggerClass;
        if (previous == null) {
            var stored = core.getDatabase().getTriggerRow(id);
            if (stored == null) {
                throw new IllegalArgumentException("Unknown Trigger: " + id);
            }
            triggerClass = stored.triggerClass();
        } else {
            triggerClass = previous.getClass().getName();
        }
        var triggerInfo = requireTriggerType(triggerClass);
        var opInfo = requireOperation(operationClass);
        Object normalizedInput = normalizeInput(opInfo.inputType(), input);
        Object normalizedConfig = normalizeConfig(triggerInfo.configType(), config);

        Trigger updated = instantiate(
            triggerInfo,
            id,
            name,
            opInfo.type(),
            normalizedInput,
            previous != null && enabled,
            normalizedConfig
        );

        if (previous == null) {
            // Repair the existing owner configuration in place. Validate activation before replacing
            // the stored row, and keep the new Trigger inactive until persistence has succeeded.
            try {
                if (enabled) {
                    updated.onEnable();
                }
                core.getDatabase().saveTrigger(id, triggerClass, updated.getName(), opInfo.type().getName(),
                    updated.getInput(), updated.getConfig(), enabled);
                updated.setEnabled(enabled);
                triggers.put(id, updated);
                return updated;
            } catch (IOException | RuntimeException | Error failure) {
                safeDisable(updated);
                throw wrapEnableFailure(failure);
            }
        }

        boolean wasEnabled = previous.isEnabled();
        if (wasEnabled) {
            previous.setEnabled(false);
            safeDisable(previous);
        }

        try {
            core.getDatabase().saveTrigger(
                id,
                triggerClass,
                updated.getName(),
                opInfo.type().getName(),
                updated.getInput(),
                updated.getConfig(),
                enabled
            );
            triggers.put(id, updated);
            if (enabled) {
                updated.onEnable();
            }
            return updated;
        } catch (IOException | RuntimeException | Error failure) {
            updated.setEnabled(false);
            safeDisable(updated);
            triggers.put(id, previous);
            try {
                core.getDatabase().saveTrigger(
                    id,
                    triggerClass,
                    previous.getName(),
                    previous.getOperationClass().getName(),
                    previous.getInput(),
                    previous.getConfig(),
                    wasEnabled
                );
            } catch (RuntimeException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            if (wasEnabled) {
                previous.setEnabled(true);
                try {
                    previous.onEnable();
                } catch (IOException | RuntimeException reenableFailure) {
                    previous.setEnabled(false);
                    safeDisable(previous);
                    failure.addSuppressed(reenableFailure);
                    try {
                        core.getDatabase().setTriggerEnabled(id, false);
                    } catch (RuntimeException rollbackFailure) {
                        failure.addSuppressed(rollbackFailure);
                    }
                }
            }
            throw wrapEnableFailure(failure);
        }
    }

    synchronized Trigger setEnabled(UUID id, boolean enabled) {
        ensureOpen();
        if (id == null) {
            throw new IllegalArgumentException("Trigger id must not be null");
        }
        Trigger trigger = triggers.get(id);
        if (trigger == null) {
            var stored = core.getDatabase().getTriggerRow(id);
            if (stored == null) {
                throw new IllegalArgumentException("Unknown Trigger: " + id);
            }
            if (enabled) {
                throw new IllegalStateException("Repair this unavailable Trigger before enabling it: " + id);
            }
            core.getDatabase().setTriggerEnabled(id, false);
            return null;
        }
        if (trigger.isEnabled() == enabled) {
            return trigger;
        }

        if (enabled) {
            try {
                trigger.setEnabled(true);
                trigger.onEnable();
                core.getDatabase().setTriggerEnabled(id, true);
            } catch (IOException | RuntimeException | Error failure) {
                trigger.setEnabled(false);
                safeDisable(trigger);
                try {
                    core.getDatabase().setTriggerEnabled(id, false);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw wrapEnableFailure(failure);
            }
        } else {
            core.getDatabase().setTriggerEnabled(id, false);
            trigger.setEnabled(false);
            safeDisable(trigger);
        }
        return trigger;
    }

    synchronized void delete(UUID id) {
        ensureOpen();
        if (id == null) {
            throw new IllegalArgumentException("Trigger id must not be null");
        }
        Trigger removed = triggers.get(id);
        if (removed == null && core.getDatabase().getTriggerRow(id) == null) {
            throw new IllegalArgumentException("Unknown Trigger: " + id);
        }
        core.getDatabase().deleteTrigger(id);
        if (removed != null) {
            triggers.remove(id);
            removed.setEnabled(false);
            safeDisable(removed);
        }
    }

    synchronized void registerEventTrigger(String eventName, EventTrigger trigger) {
        eventIndex.computeIfAbsent(eventName, ignored -> new LinkedHashSet<>()).add(trigger);
    }

    synchronized void unregisterEventTrigger(String eventName, EventTrigger trigger) {
        Set<EventTrigger> registered = eventIndex.get(eventName);
        if (registered != null) {
            registered.remove(trigger);
            if (registered.isEmpty()) {
                eventIndex.remove(eventName);
            }
        }
    }

    List<UUID> emitEvent(String eventName, Object eventData) {
        if (eventName == null || eventName.isBlank()) {
            throw new IllegalArgumentException("Event name must not be blank");
        }
        String normalizedName = eventName.strip();
        List<EventTrigger> targets;
        synchronized (this) {
            ensureOpen();
            Set<EventTrigger> registered = eventIndex.get(normalizedName);
            if (registered == null || registered.isEmpty()) {
                return List.of();
            }
            targets = List.copyOf(registered);
            activeEmissions++;
        }

        try {
            var runIds = new ArrayList<UUID>(targets.size());
            for (EventTrigger trigger : targets) {
                if (!trigger.isEnabled()) {
                    continue;
                }
                try {
                    Run run = trigger.fireAndReturnRun(eventData);
                    runIds.add(run.getId());
                } catch (RuntimeException failure) {
                    logger.log(
                        Level.WARNING,
                        "EventTrigger '" + trigger.getName() + "' (" + trigger.getId()
                            + ") failed for event '" + normalizedName + "'",
                        failure
                    );
                }
            }
            return List.copyOf(runIds);
        } finally {
            synchronized (this) {
                activeEmissions--;
                if (activeEmissions == 0) {
                    notifyAll();
                }
            }
        }
    }

    UUID fireTrigger(UUID id, Object eventData) {
        if (id == null) {
            throw new IllegalArgumentException("Trigger id must not be null");
        }
        Trigger target;
        synchronized (this) {
            ensureOpen();
            target = triggers.get(id);
            if (target == null) {
                throw new IllegalArgumentException("Unknown Trigger: " + id);
            }
            if (!target.isEnabled()) {
                return null;
            }
            activeEmissions++;
        }
        try {
            Run started = target.onManualActivation(eventData);
            return started == null ? null : started.getId();
        } finally {
            synchronized (this) {
                activeEmissions--;
                if (activeEmissions == 0) {
                    notifyAll();
                }
            }
        }
    }

    @Override
    public void close() {
        List<Trigger> snapshot;
        ScheduledExecutorService schedulerToStop;
        boolean interrupted = false;
        synchronized (this) {
            boolean firstClose = !closed;
            closed = true;
            while (activeEmissions > 0) {
                try {
                    wait();
                } catch (InterruptedException caught) {
                    interrupted = true;
                }
            }
            if (!firstClose) {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
                return;
            }
            snapshot = List.copyOf(triggers.values());
            triggers.clear();
            eventIndex.clear();
            schedulerToStop = scheduler;
            scheduler = null;
            activeSchedules = 0;
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        for (Trigger trigger : snapshot) {
            trigger.setEnabled(false);
            safeShutdown(trigger);
        }
        if (schedulerToStop != null) {
            schedulerToStop.shutdownNow();
        }
        desktopTriggerMonitor.close();
        directoryWatcher.close();
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("TriggerRegistry is closed");
        }
    }

    private Core.TriggerInfo requireTriggerType(String triggerClass) {
        if (triggerClass == null || triggerClass.isBlank()) {
            throw new IllegalArgumentException("Trigger class must not be blank");
        }
        var info = core.getTriggerTypes().get(triggerClass.strip());
        if (info == null) {
            throw new IllegalArgumentException("Unknown Trigger type: " + triggerClass);
        }
        return info;
    }

    private Core.OperationInfo requireOperation(String operationClass) {
        if (operationClass == null || operationClass.isBlank()) {
            throw new IllegalArgumentException("Operation class must not be blank");
        }
        var info = core.getOperations().get(operationClass.strip());
        if (info == null) {
            throw new IllegalArgumentException("Unknown Operation: " + operationClass);
        }
        return info;
    }

    private static Object normalizeInput(Class<?> inputType, Object input) {
        if (input == null || inputType == Void.class) {
            return null;
        }
        if (!inputType.isInstance(input)) {
            throw new IllegalArgumentException(
                "Configured input of type " + input.getClass().getName()
                    + " is incompatible with Operation input type " + inputType.getName()
            );
        }
        return input;
    }

    private static Object normalizeConfig(Class<?> configType, Object config) {
        if (configType == Void.class) {
            return null;
        }
        if (config == null) {
            return null;
        }
        if (!configType.isInstance(config)) {
            throw new IllegalArgumentException(
                "Trigger config of type " + config.getClass().getName()
                    + " is incompatible with " + configType.getName()
            );
        }
        return config;
    }

    private Trigger instantiate(
        Core.TriggerInfo info,
        UUID id,
        String name,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled,
        Object config
    ) {
        try {
            if (info.constructor().getParameterCount() == 6) {
                return info.constructor().newInstance(core, id, name, operationClass, input, enabled);
            }
            return info.constructor().newInstance(core, id, name, operationClass, input, enabled, config);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalArgumentException("Cannot construct Trigger " + info.type().getName(), cause);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalArgumentException("Cannot construct Trigger " + info.type().getName(), failure);
        }
    }

    private static void safeDisable(Trigger trigger) {
        try {
            trigger.close();
        } catch (RuntimeException failure) {
            logger.log(Level.WARNING, "Cannot disable Trigger " + trigger.getId(), failure);
        }
    }

    private static void safeShutdown(Trigger trigger) {
        try {
            trigger.onShutdown();
        } catch (RuntimeException failure) {
            logger.log(Level.WARNING, "Cannot shut down Trigger " + trigger.getId(), failure);
        }
    }

    private static RuntimeException wrapEnableFailure(Throwable failure) {
        if (failure instanceof RuntimeException runtime) {
            return runtime;
        }
        if (failure instanceof Error error) {
            throw error;
        }
        return new IllegalStateException("Cannot enable Trigger: " + failure.getMessage(), failure);
    }
}
