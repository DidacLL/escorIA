package escoria.core;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.DeclaredEvent;
import escoria.protocol.Notification;
import escoria.protocol.SystemResources;

import io.github.classgraph.ClassGraph;

/**
 * Resident backend process of escorIA.
 *
 * <p>Owns startup and shutdown lifecycle: initializes writable directories and file logging, opens
 * SQLite ({@link Database}), discovers available {@link Operation} subclasses and {@link Family}
 * interfaces once at startup, resumes interrupted resumable Runs, and starts the loopback TCP
 * server ({@link CoreServer}).
 *
 * <p>Core runs independently of any frontend (Dashboard, Companion) and stays free of JSON or
 * transport concerns; JSON conversion belongs strictly to {@link CoreEndpoints} and {@link Database}.
 */
public class Core {

    private static final Logger logger = Logger.getLogger(Core.class.getName());

    /** Discovered concrete Operation class and its concrete {@code <I, O>} classes. */
    public record OperationInfo(
        Class<? extends Operation<?, ?>> type,
        Class<?> inputType,
        Class<?> outputType
    ) {}

    /** Discovered Family interface and its concrete {@code <I, O>} classes. */
    public record FamilyInfo(
        Class<?> type,
        Class<?> inputType,
        Class<?> outputType
    ) {}

    /** Discovered Trigger subclass and its concrete configuration class (or {@code Void.class}). */
    public record TriggerInfo(
        Class<? extends Trigger<?>> type,
        Class<?> configType
    ) {}

    private final Path rootDirectory;
    private volatile Map<String, OperationInfo> operations = Map.of();
    private volatile Map<String, FamilyInfo> families = Map.of();
    private volatile Map<String, TriggerInfo> triggerTypes = Map.of();
    private final OwnerNotifications ownerNotifications = new OwnerNotifications();

    private URLClassLoader routineClassLoader;
    private FileHandler logHandler;
    private volatile RunExecutor executor;
    private RoutineCompiler routineCompiler;
    private RoutineAuthoring routineAuthoring;
    private volatile Database database;
    private volatile CoreServer server;
    private SystemResourceProbe resourceProbe;
    private volatile TriggerRegistry triggerRegistry;
    private volatile boolean started;

    public Core() {
        this(ApplicationPaths.ROOT);
    }

    /** Package-private constructor for isolated tests using an explicit root directory. */
    Core(Path rootDirectory) {
        this.rootDirectory = java.util.Objects.requireNonNull(rootDirectory, "rootDirectory").toAbsolutePath().normalize();
    }

    public static void main(String[] args) throws IOException {
        var core = new Core();
        core.start();

        Runtime.getRuntime().addShutdownHook(
            new Thread(core::stop)
        );
    }

    /** Initializes storage, logging, discovery, triggers, crash recovery and the local TCP server. */
    public synchronized void start() throws IOException {
        try {
            // Bind the loopback port first so a duplicate Core fails before opening SQLite or resuming Runs.
            server = new CoreServer(this);
            server.bind();

            Path directory = rootDirectory;
            Path classes = directory.resolve("classes");
            Path logs = directory.resolve("logs");

            Files.createDirectories(directory.resolve("configuration"));
            Files.createDirectories(directory.resolve("information"));
            Files.createDirectories(classes);
            Files.createDirectories(logs);

            // Append ordinary java.util.logging output to files the Dashboard can read directly.
            logHandler = new FileHandler(
                logs.resolve("core-%u.log").toString(),
                true
            );
            logHandler.setFormatter(new SimpleFormatter());
            Logger.getLogger("").addHandler(logHandler);

            database = new Database(directory.resolve("escoria.db"));
            database.open();
            resourceProbe = new SystemResourceProbe(directory);

            executor = new RunExecutor(this);
            routineCompiler = new RoutineCompiler(this, classes);
            routineAuthoring = new RoutineAuthoring(database, routineCompiler);

            discoverOperations(classes);

            ownerNotifications.open();

            triggerRegistry = new TriggerRegistry(this);
            triggerRegistry.start();

            resumeInterruptedRuns();

            server.start();
            started = true;
            triggerRegistry.emit(TriggerRegistry.EVENT_CORE_STARTUP, null);
        } catch (IOException | RuntimeException | Error failure) {
            stop();
            throw failure;
        }
    }

    /** Stops frontend requests, interrupts ongoing Runs, emits core.shutdown, awaits exit and drains database writes. */
    public synchronized void stop() {
        boolean wasStarted = started;
        started = false;

        // 1. Stop external TCP callers first so no new requests arrive during teardown.
        CoreServer currentServer = server;
        server = null;
        if (currentServer != null) {
            currentServer.stop();
        }

        ownerNotifications.close();

        // 2. Interrupt already-running non-checkpointed Runs BEFORE emitting core.shutdown so
        //    shutdown hooks themselves are not interrupted and can still invoke core.run(...).
        RunExecutor currentExecutor = executor;
        if (currentExecutor != null) {
            currentExecutor.interruptActiveRuns();
        }

        // 3. Emit core.shutdown (if Core actually started) and close all trigger listeners.
        TriggerRegistry registry = triggerRegistry;
        triggerRegistry = null;
        if (registry != null) {
            if (wasStarted && registry.hasEventListeners(TriggerRegistry.EVENT_CORE_SHUTDOWN)) {
                registry.emit(TriggerRegistry.EVENT_CORE_SHUTDOWN, null);
            }
            try {
                registry.close();
            } catch (Exception failure) {
                logger.log(Level.WARNING, "Cannot close trigger registry", failure);
            }
        }

        // 4. Keep executor and database non-null until all active + shutdown Runs finish.
        if (currentExecutor != null) {
            currentExecutor.awaitCompletion();
            executor = null;
        }

        Database currentDatabase = database;
        database = null;
        if (currentDatabase != null) {
            currentDatabase.close();
        }

        if (logHandler != null) {
            Logger.getLogger("").removeHandler(logHandler);
            logHandler.close();
            logHandler = null;
        }
        if (routineClassLoader != null) {
            try {
                routineClassLoader.close();
            } catch (IOException ignored) {
                // Best-effort cleanup on shutdown.
            }
            routineClassLoader = null;
        }
    }

    /** Restarts only interrupted Runs that recorded a checkpoint; others remain historical rows. */
    private void resumeInterruptedRuns() {
        for (var saved : database.getInterruptedRunsWithCheckpoint()) {
            try {
                executor.resume(saved);
            } catch (RuntimeException failure) {
                logger.log(Level.WARNING, "Cannot resume Run " + saved.id(), failure);
            }
        }
    }

    /**
     * Scans the application classpath (shipped JARs + compiled Routines in {@code classes/}) once
     * at startup, without instantiating Operations. Invalid candidates are logged and skipped so
     * a broken class never blocks Core startup.
     */
    private void discoverOperations(Path classesDir) {
        var discoveredOperations = new HashMap<String, OperationInfo>();
        var discoveredFamilies = new HashMap<String, FamilyInfo>();
        var discoveredTriggers = new HashMap<String, TriggerInfo>();

        var graph = new ClassGraph().enableClassInfo();

        // Include classes/ automatically when not already on java.class.path (e.g. IntelliJ / CLI runs).
        Path normalizedClasses = classesDir.toAbsolutePath().normalize();
        if (Files.isDirectory(normalizedClasses) && !isOnClasspath(normalizedClasses)) {
            try {
                routineClassLoader = new URLClassLoader(
                    new URL[] { normalizedClasses.toUri().toURL() },
                    Core.class.getClassLoader()
                );
                graph.addClassLoader(routineClassLoader);
            } catch (MalformedURLException failure) {
                logger.log(Level.WARNING, "Cannot load compiled Routines from " + normalizedClasses, failure);
            }
        }

        try (var scan = graph.scan()) {

            for (var candidate : scan.getSubclasses(Operation.class.getName())) {
                if (candidate.isAbstract()
                    || !candidate.isPublic()
                    || candidate.isAnonymousInnerClass()
                    || (candidate.isInnerClass() && !candidate.isStatic())) {
                    continue;
                }

                try {
                    @SuppressWarnings("unchecked")
                    var type = (Class<? extends Operation<?, ?>>) candidate.loadClass();
                    if (Modifier.isAbstract(type.getModifiers()) || type.isLocalClass()) {
                        continue;
                    }
                    // Class-based invocation and recovery require a public (Core) constructor.
                    type.getConstructor(Core.class);
                    discoveredOperations.put(type.getName(), resolveOperation(type));
                } catch (NoSuchMethodException missing) {
                    logger.log(Level.WARNING,
                        "Skipping Operation without public (Core) constructor: " + candidate.getName());
                } catch (RuntimeException | LinkageError failure) {
                    logger.log(Level.WARNING,
                        "Skipping unloadable or invalid Operation: " + candidate.getName(), failure);
                }
            }

            for (var candidate : scan.getClassesImplementing(Family.class.getName())) {
                if (!candidate.isInterface() || !candidate.isPublic()) {
                    continue;
                }

                try {
                    var family = candidate.loadClass();
                    var info = resolveFamily(family);
                    if (info != null) {
                        discoveredFamilies.put(family.getName(), info);
                    }
                } catch (RuntimeException | LinkageError failure) {
                    logger.log(Level.WARNING,
                        "Skipping unloadable or invalid Family: " + candidate.getName(), failure);
                }
            }

            for (var candidate : scan.getSubclasses(Trigger.class.getName())) {
                if (candidate.isAbstract()
                    || !candidate.isPublic()
                    || candidate.isAnonymousInnerClass()
                    || (candidate.isInnerClass() && !candidate.isStatic())) {
                    continue;
                }

                try {
                    @SuppressWarnings("unchecked")
                    var type = (Class<? extends Trigger<?>>) candidate.loadClass();
                    if (Modifier.isAbstract(type.getModifiers()) || type.isLocalClass()) {
                        continue;
                    }
                    var info = resolveTrigger(type);
                    type.getConstructor(Core.class, Trigger.Binding.class, info.configType());
                    discoveredTriggers.put(type.getName(), info);
                } catch (NoSuchMethodException missing) {
                    logger.log(Level.WARNING,
                        "Skipping Trigger without public (Core, Binding, C) constructor: " + candidate.getName());
                } catch (RuntimeException | LinkageError failure) {
                    logger.log(Level.WARNING,
                        "Skipping unloadable or invalid Trigger: " + candidate.getName(), failure);
                }
            }
        }

        operations = Map.copyOf(discoveredOperations);
        families = Map.copyOf(discoveredFamilies);
        triggerTypes = Map.copyOf(discoveredTriggers);
    }

    private static boolean isOnClasspath(Path directory) {
        String classpath = System.getProperty("java.class.path", "");
        for (String entry : classpath.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
            if (entry.isBlank()) {
                continue;
            }
            try {
                if (directory.equals(Path.of(entry).toAbsolutePath().normalize())) {
                    return true;
                }
            } catch (RuntimeException ignored) {
                // Ignore wildcard or malformed classpath entries.
            }
        }
        return false;
    }

    /**
     * Extracts the concrete {@code (I, O)} classes of an Operation by walking its superclass chain
     * to {@code Operation<I, O>} and propagating {@link TypeVariable} bindings across intermediate
     * abstract classes (including {@link Routine}, {@link ResumableRoutine}, and domain bases).
     *
     * <p>Rejects parameterized top-level types (e.g. {@code List<String>}); Operations use simple
     * types, arrays, {@code Void}, or plain {@code record}s so discovery, JSON conversion and
     * Routine source generation stay on plain {@code Class<?>}.
     */
    private static OperationInfo resolveOperation(Class<? extends Operation<?, ?>> type) {
        Type[] args = resolveTypeArguments(type, Operation.class, Map.of());
        if (args != null && args[0] instanceof Class<?> in && args[1] instanceof Class<?> out) {
            return new OperationInfo(type, in, out);
        }

        throw new IllegalStateException(
            "Operation input and output types must be concrete classes: " + type.getName()
        );
    }

    /**
     * Extracts the concrete {@code (I, O)} classes from a Family interface (or sub-interface)
     * extending {@code Family<I, O>}. Returns {@code null} if {@code family} does not extend
     * {@code Family}.
     */
    private static FamilyInfo resolveFamily(Class<?> family) {
        Type[] args = resolveTypeArguments(family, Family.class, Map.of());
        if (args == null) {
            return null;
        }
        if (args[0] instanceof Class<?> in && args[1] instanceof Class<?> out) {
            return new FamilyInfo(family, in, out);
        }
        throw new IllegalStateException(
            "Family input and output types must be concrete classes: " + family.getName()
        );
    }

    private static TriggerInfo resolveTrigger(Class<? extends Trigger<?>> type) {
        Type[] args = resolveTypeArguments(type, Trigger.class, Map.of());
        if (args != null && args[0] instanceof Class<?> configType) {
            return new TriggerInfo(type, configType);
        }
        throw new IllegalStateException(
            "Trigger config type must be a concrete class: " + type.getName()
        );
    }

    /** Walks superclasses and interfaces propagating TypeVariable bindings until {@code target}. */
    private static Type[] resolveTypeArguments(
        Class<?> current,
        Class<?> target,
        Map<TypeVariable<?>, Type> bindings
    ) {
        Type superType = current.getGenericSuperclass();
        if (superType != null) {
            Type[] resolved = followGenericType(superType, target, bindings);
            if (resolved != null) {
                return resolved;
            }
        }
        for (Type iface : current.getGenericInterfaces()) {
            Type[] resolved = followGenericType(iface, target, bindings);
            if (resolved != null) {
                return resolved;
            }
        }
        return null;
    }

    private static Type[] followGenericType(
        Type genericType,
        Class<?> target,
        Map<TypeVariable<?>, Type> bindings
    ) {
        if (genericType instanceof ParameterizedType pt && pt.getRawType() instanceof Class<?> raw) {
            Type[] actual = pt.getActualTypeArguments();
            Type[] substituted = new Type[actual.length];
            for (int i = 0; i < actual.length; i++) {
                substituted[i] = actual[i] instanceof TypeVariable<?> tv
                    ? bindings.getOrDefault(tv, tv)
                    : actual[i];
            }
            if (raw == target) {
                return substituted;
            }
            TypeVariable<?>[] params = raw.getTypeParameters();
            var next = new HashMap<TypeVariable<?>, Type>();
            for (int i = 0; i < params.length && i < substituted.length; i++) {
                next.put(params[i], substituted[i]);
            }
            return resolveTypeArguments(raw, target, next);
        }
        if (genericType instanceof Class<?> raw && raw != Object.class) {
            return resolveTypeArguments(raw, target, Map.of());
        }
        return null;
    }

    /** Reads the host's available resources without changing any settings. */
    public SystemResources getSystemResources() {
        return resourceProbe.read();
    }

    /** Discovered Family interfaces keyed by fully qualified name. */
    public Map<String, FamilyInfo> getFamilies() {
        return families;
    }

    public Map<String, TriggerInfo> getTriggerTypes() {
        return triggerTypes;
    }

    /** Discovered concrete Operation classes keyed by fully qualified name. */
    public Map<String, OperationInfo> getOperations() {
        return operations;
    }

    /** Starts {@code operation} on a new platform thread and returns its {@link Run} immediately. */
    public <I, O> Run run(Operation<I, O> operation, I input) {
        return executor.run(operation, input);
    }

    /** Constructs a fresh instance of {@code type} and starts it, returning its {@link Run} immediately. */
    public <I, O> Run run(Class<? extends Operation<I, O>> type, I input) {
        return executor.run(type, input);
    }

    /** Returns the in-memory session {@link Run} for {@code id}, or {@code null} if from an earlier session. */
    public Run getRun(UUID id) {
        return executor.getRun(id);
    }

    /**
     * Queues a one-way notification for any connected UI (Dashboard, Companion) and returns its
     * generated UUID immediately so the publisher can update or withdraw it later, or {@code null}
     * if Core is not currently accepting notifications (before startup or during shutdown).
     * Automatically attributes the enclosing Run UUID when called inside a Run.
     */
    public UUID notifyOwner(String message) {
        return ownerNotifications.post(currentRunId(), message);
    }

    /** Updates the text of an existing pending notification; returns {@code true} if still pending. */
    public boolean updateNotification(UUID id, String message) {
        return ownerNotifications.update(id, message);
    }

    /** Withdraws a pending notification or cancels a pending question; returns {@code true} if removed. */
    public boolean withdrawNotification(UUID id) {
        return ownerNotifications.withdraw(id);
    }

    /** Interrupts an active Run by UUID; returns {@code true} if the Run was active. */
    public boolean stopRun(UUID id) {
        RunExecutor current = executor;
        return current != null && current.stop(id);
    }

    /** Declares a named event so frontends can list it when configuring {@link EventTrigger}s. */
    public void declareEvent(String name, String description) {
        getTriggerRegistry().declareEvent(name, description);
    }

    /** Returns all declared events known to Core. */
    public List<DeclaredEvent> getEvents() {
        return getTriggerRegistry().getEvents();
    }

    /** Emits a named event, firing every enabled {@link EventTrigger} bound to {@code eventName}. */
    public void emit(String eventName, Object payload) {
        TriggerRegistry registry = triggerRegistry;
        if (registry != null) {
            registry.emit(eventName, payload);
        }
    }

    /** Returns all loaded triggers in Core. */
    public List<Trigger<?>> getTriggers() {
        return getTriggerRegistry().getTriggers();
    }

    /** Persists a trigger in Core and updates its live activation immediately. */
    public Trigger<?> saveTrigger(Trigger<?> trigger) {
        return getTriggerRegistry().save(trigger);
    }

    /** Enables or disables a trigger live without restarting Core. */
    public void setTriggerEnabled(UUID id, boolean enabled) {
        getTriggerRegistry().setEnabled(id, enabled);
    }

    /** Deletes a persisted trigger and stops it if active. */
    public void deleteTrigger(UUID id) {
        getTriggerRegistry().delete(id);
    }

    TriggerRegistry getTriggerRegistry() {
        TriggerRegistry registry = triggerRegistry;
        if (registry == null) {
            throw new IllegalStateException("Core is not started.");
        }
        return registry;
    }

    void onRunFinished(Run run) {
        if (!started) {
            return;
        }
        TriggerRegistry registry = triggerRegistry;
        if (registry != null && registry.hasEventListeners(TriggerRegistry.EVENT_RUN_FINISHED)) {
            var event = new RunFinishedEvent(
                run.getId(),
                run.getCallerId(),
                run.getOperation().getClass().getName(),
                run.getException() != null
            );
            registry.emit(TriggerRegistry.EVENT_RUN_FINISHED, event);
        }
    }

    /**
     * Queues a question for any connected UI and blocks only the calling thread until the owner
     * replies (other Runs continue concurrently). Survives frontend disconnect/reconnect.
     * Shutdown cancels pending questions and prevents new ones from waiting.
     */
    public String askOwner(String message) {
        return ownerNotifications.ask(currentRunId(), message);
    }

    List<Notification> getNotifications() {
        return ownerNotifications.list();
    }

    void respondNotification(UUID id, String answer) {
        ownerNotifications.respond(id, answer);
    }

    private UUID currentRunId() {
        RunExecutor current = executor;
        return current == null ? null : current.currentRunId();
    }

    RunExecutor getRunExecutor() {
        return executor;
    }

    RoutineAuthoring getRoutineAuthoring() {
        return routineAuthoring;
    }

    public RoutineCompiler getRoutineCompiler() {
        return routineCompiler;
    }

    public Database getDatabase() {
        return database;
    }
}
