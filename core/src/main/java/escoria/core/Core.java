package escoria.core;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.LocalProtocol;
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

    /** Discovered concrete Trigger subclass, its configuration class and invocation constructor. */
    public record TriggerInfo(
        Class<? extends Trigger> type,
        Class<?> configType,
        Constructor<? extends Trigger> constructor
    ) {}

    private final Path root;
    private final Path socketPath;
    private final int port;

    private Map<String, OperationInfo> operations = Map.of();
    private Map<String, FamilyInfo> families = Map.of();
    private Map<String, TriggerInfo> triggerTypes = Map.of();
    private final OwnerNotifications ownerNotifications = new OwnerNotifications();

    private URLClassLoader routineClassLoader;
    private FileHandler logHandler;
    private RunExecutor executor;
    private RoutineCompiler routineCompiler;
    private RoutineAuthoring routineAuthoring;
    private Database database;
    private CoreServer server;
    private SystemResourceProbe resourceProbe;
    private TriggerRegistry triggerRegistry;

    /** Creates a Core rooted at {@link ApplicationPaths#ROOT} using an {@code AF_UNIX} socket. */
    public Core() {
        this(ApplicationPaths.ROOT);
    }

    /** Creates a Core rooted at {@code root} using an {@code AF_UNIX} socket derived from {@code root}. */
    public Core(Path root) {
        this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
        this.socketPath = LocalProtocol.socketPath(this.root);
        this.port = -1;
    }

    /** Creates a Core rooted at {@code root} binding an explicit loopback TCP server to {@code port}. */
    public Core(Path root, int port) {
        if (port < 0) {
            throw new IllegalArgumentException("Port must be >= 0: " + port);
        }
        this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
        this.socketPath = null;
        this.port = port;
    }

    /** Returns the normalized writable root directory for this Core instance. */
    public Path getRoot() {
        return root;
    }

    /** Returns the bound {@code AF_UNIX} socket path, or {@code null} when bound via TCP port. */
    public Path getSocketPath() {
        return server != null ? server.getSocketPath() : socketPath;
    }

    /** Returns the bound loopback TCP port, or {@code -1} when bound via {@code AF_UNIX}. */
    public int getPort() {
        return server != null ? server.getPort() : port;
    }

    public static void main(String[] args) throws IOException {
        var core = new Core();
        core.start();

        Runtime.getRuntime().addShutdownHook(
            new Thread(core::stop)
        );
    }

    /** Initializes storage, discovery, Triggers, crash recovery and the local IPC server. */
    public synchronized void start() throws IOException {
        try {
            // Bind the IPC endpoint first so a duplicate Core fails before opening SQLite or resuming Runs.
            server = socketPath != null ? new CoreServer(this, socketPath) : new CoreServer(this, port);
            server.bind();

            Path directory = root;
            Path configuration = directory.resolve("configuration");
            Path information = directory.resolve("information");
            Path classes = directory.resolve("classes");
            Path logs = directory.resolve("logs");

            Files.createDirectories(configuration);
            Files.createDirectories(information);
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
            triggerRegistry.loadPersistedTriggers();
            resumeInterruptedRuns();

            server.start();
        } catch (IOException | RuntimeException | Error failure) {
            stop();
            throw failure;
        }
    }

    /** Stops frontend requests, deactivates Triggers, awaits active computation and drains database writes. */
    public synchronized void stop() {
        ownerNotifications.close();

        if (server != null) {
            server.stop();
        }
        if (triggerRegistry != null) {
            triggerRegistry.close();
            triggerRegistry = null;
        }
        if (executor != null) {
            executor.awaitCompletion();
        }
        if (database != null) {
            database.close();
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
    private void discoverOperations(Path classes) {
        var discoveredOperations = new HashMap<String, OperationInfo>();
        var discoveredFamilies = new HashMap<String, FamilyInfo>();
        var discoveredTriggers = new HashMap<String, TriggerInfo>();

        var graph = new ClassGraph().enableClassInfo();

        // Include classes/ automatically when not already on java.class.path (e.g. IntelliJ / CLI runs).
        Path classesDir = classes.toAbsolutePath().normalize();
        if (Files.isDirectory(classesDir) && !isOnClasspath(classesDir)) {
            try {
                routineClassLoader = new URLClassLoader(
                    new URL[] { classesDir.toUri().toURL() },
                    Core.class.getClassLoader()
                );
                graph.addClassLoader(routineClassLoader);
            } catch (MalformedURLException failure) {
                logger.log(Level.WARNING, "Cannot load compiled Routines from " + classesDir, failure);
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
                    var type = (Class<? extends Trigger>) candidate.loadClass();
                    if (Modifier.isAbstract(type.getModifiers()) || type.isLocalClass()) {
                        continue;
                    }
                    discoveredTriggers.put(type.getName(), resolveTrigger(type));
                } catch (RuntimeException | LinkageError failure) {
                    logger.log(
                        Level.WARNING,
                        "Skipping unloadable or invalid Trigger: " + candidate.getName(),
                        failure
                    );
                }
            }
        }

        operations = Map.copyOf(discoveredOperations);
        families = Map.copyOf(discoveredFamilies);
        triggerTypes = Map.copyOf(discoveredTriggers);
    }

    @SuppressWarnings("unchecked")
    private static TriggerInfo resolveTrigger(Class<? extends Trigger> type) {
        Constructor<? extends Trigger> matched = null;
        Class<?> matchedConfigType = null;

        for (Constructor<?> rawCtor : type.getConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 6 && params.length != 7) {
                continue;
            }
            if (params[0] != Core.class
                || params[1] != UUID.class
                || params[2] != String.class
                || params[3] != Class.class
                || params[4] != Object.class
                || params[5] != boolean.class) {
                continue;
            }

            Class<?> configType;
            if (params.length == 6) {
                configType = Void.class;
            } else {
                Type genericConfig = rawCtor.getGenericParameterTypes()[6];
                if (!(genericConfig instanceof Class<?> concreteConfig)) {
                    continue;
                }
                configType = concreteConfig;
            }

            if (matched != null) {
                throw new IllegalStateException("Ambiguous Trigger constructors on " + type.getName());
            }
            matched = (Constructor<? extends Trigger>) rawCtor;
            matchedConfigType = configType;
        }

        if (matched == null) {
            throw new IllegalStateException(
                "Trigger subclass must declare a public (Core, UUID, String, Class, Object, boolean[, Config]) constructor: "
                    + type.getName()
            );
        }
        return new TriggerInfo(type, matchedConfigType, matched);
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

    /** Discovered concrete Operation classes keyed by fully qualified name. */
    public Map<String, OperationInfo> getOperations() {
        return operations;
    }

    /** Discovered concrete Trigger classes keyed by fully qualified name. */
    public Map<String, TriggerInfo> getTriggerTypes() {
        return triggerTypes;
    }

    /** Returns all configured Triggers currently registered in this Core. */
    public List<Trigger> getTriggers() {
        return requireTriggerRegistry().list();
    }

    /** Returns the configured Trigger with {@code id}, or {@code null} if not found. */
    public Trigger getTrigger(UUID id) {
        return requireTriggerRegistry().get(id);
    }

    /**
     * Creates, persists and optionally enables a new Trigger bound to an Operation.
     *
     * @param triggerClass   fully qualified class name of a discovered {@link Trigger} subclass
     * @param name           owner-facing Trigger name
     * @param operationClass fully qualified class name of a discovered {@link Operation}
     * @param input          optional configured Operation input, or {@code null}
     * @param config         Trigger-specific configuration object, or {@code null} for {@code Void}
     * @param enabled        whether to activate the Trigger immediately
     * @return the created Trigger instance
     */
    public Trigger createTrigger(
        String triggerClass,
        String name,
        String operationClass,
        Object input,
        Object config,
        boolean enabled
    ) {
        return requireTriggerRegistry().create(triggerClass, name, operationClass, input, config, enabled);
    }

    /**
     * Updates an existing Trigger's name, bound Operation, input, configuration and enabled state.
     * Its {@link Trigger} subclass remains immutable.
     */
    public Trigger updateTrigger(
        UUID id,
        String name,
        String operationClass,
        Object input,
        Object config,
        boolean enabled
    ) {
        return requireTriggerRegistry().update(id, name, operationClass, input, config, enabled);
    }

    /** Enables or disables a persisted Trigger live. Returns null when disabling an unavailable binding. */
    public Trigger setTriggerEnabled(UUID id, boolean enabled) {
        return requireTriggerRegistry().setEnabled(id, enabled);
    }

    /** Deletes a Trigger from Core and SQLite, deactivating any active listener for it. */
    public void deleteTrigger(UUID id) {
        requireTriggerRegistry().delete(id);
    }

    /** Declares or updates a named event in SQLite for discovery and {@link EventTrigger} binding. */
    public void declareEvent(String name, String description) {
        if (database == null) {
            throw new IllegalStateException("Core is not started");
        }
        database.declareEvent(name, description);
    }

    /** Returns all declared named events ordered by name. */
    public List<DeclaredEvent> getDeclaredEvents() {
        if (database == null) {
            throw new IllegalStateException("Core is not started");
        }
        return database.getDeclaredEvents();
    }

    /**
     * Emits a named event to all enabled {@link EventTrigger}s registered for {@code eventName}.
     *
     * @param eventName name of the event being emitted
     * @param eventData optional event payload (may be {@code null})
     * @return UUIDs of any Runs started by matching Triggers
     */
    public List<UUID> emitEvent(String eventName, Object eventData) {
        return requireTriggerRegistry().emitEvent(eventName, eventData);
    }

    List<UUID> emitEventPayload(String eventName, EventPayload payload) {
        return requireTriggerRegistry().emitEvent(eventName, payload);
    }

    private TriggerRegistry requireTriggerRegistry() {
        TriggerRegistry registry = triggerRegistry;
        if (registry == null) {
            throw new IllegalStateException("Core is not started");
        }
        return registry;
    }

    TriggerRegistry getTriggerRegistry() {
        return requireTriggerRegistry();
    }

    DirectoryWatcher getDirectoryWatcher() {
        return requireTriggerRegistry().getDirectoryWatcher();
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
     * Requests interruption of a single active Run in this session without affecting unrelated Runs.
     *
     * @param id UUID of the Run to stop
     * @return {@code true} if the Run was active and interruption was signaled, {@code false} otherwise
     */
    public boolean stopRun(UUID id) {
        return executor != null && id != null && executor.stop(id);
    }

    /**
     * Queues a one-way notification for any connected UI (Dashboard, Companion) and returns
     * its identifier immediately (or {@code null} if Core is not accepting notifications).
     * Automatically attributes the enclosing Run UUID when called inside a Run.
     */
    public UUID notifyOwner(String message) {
        return ownerNotifications.post(currentRunId(), message);
    }

    /**
     * Updates the message of a pending notification previously published via {@link #notifyOwner(String)}.
     *
     * @param id      notification identifier returned by {@link #notifyOwner(String)}
     * @param message replacement message text
     * @return {@code true} if the notification was still pending and updated, {@code false} otherwise
     */
    public boolean updateNotification(UUID id, String message) {
        return ownerNotifications.update(id, message);
    }

    /**
     * Withdraws a pending notification previously published via {@link #notifyOwner(String)}.
     *
     * @param id notification identifier returned by {@link #notifyOwner(String)}
     * @return {@code true} if the notification was still pending and removed, {@code false} otherwise
     */
    public boolean dismissNotification(UUID id) {
        return ownerNotifications.dismiss(id);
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
        return executor == null ? null : executor.currentRunId();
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
