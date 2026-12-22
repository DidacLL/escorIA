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
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import escoria.protocol.ApplicationPaths;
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

    private record PendingNotification(
        Notification notification,
        CompletableFuture<String> reply
    ) {}

    private Map<String, OperationInfo> operations = Map.of();
    private Map<String, FamilyInfo> families = Map.of();
    private final Map<UUID, PendingNotification> notifications = new HashMap<>();
    private boolean notificationsOpen; // Guarded by notifications.

    private URLClassLoader routineClassLoader;
    private FileHandler logHandler;
    private RunExecutor executor;
    private RoutineCompiler routineCompiler;
    private RoutineAuthoring routineAuthoring;
    private Database database;
    private CoreServer server;
    private SystemResourceProbe resourceProbe;

    public static void main(String[] args) throws IOException {
        var core = new Core();
        core.start();

        Runtime.getRuntime().addShutdownHook(
            new Thread(core::stop)
        );
    }

    /** Initializes storage, logging, discovery, crash recovery and the local TCP server. */
    public void start() throws IOException {
        try {
            // Bind the loopback port first so a duplicate Core fails before opening SQLite or resuming Runs.
            server = new CoreServer(this);
            server.bind();

            Path directory = ApplicationPaths.ROOT;
            Path classes = ApplicationPaths.CLASSES;
            Path logs = ApplicationPaths.LOGS;

            Files.createDirectories(ApplicationPaths.CONFIGURATION);
            Files.createDirectories(ApplicationPaths.INFORMATION);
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

            discoverOperations();

            synchronized (notifications) {
                notificationsOpen = true;
            }
            resumeInterruptedRuns();

            server.start();
        } catch (IOException | RuntimeException | Error failure) {
            stop();
            throw failure;
        }
    }

    /** Stops frontend requests, awaits active computation and drains pending database writes. */
    public void stop() {
        synchronized (notifications) {
            notificationsOpen = false;
            notifications.values().forEach(pending -> {
                if (pending.reply() != null) pending.reply().cancel(true);
            });
            notifications.clear();
        }
        if (server != null) {
            server.stop();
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
    private void discoverOperations() {
        var discoveredOperations = new HashMap<String, OperationInfo>();
        var discoveredFamilies = new HashMap<String, FamilyInfo>();

        var graph = new ClassGraph().enableClassInfo();

        // Include ApplicationPaths.CLASSES automatically when not already on java.class.path (e.g. IntelliJ / CLI runs).
        Path classesDir = ApplicationPaths.CLASSES.toAbsolutePath().normalize();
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
        }

        operations = Map.copyOf(discoveredOperations);
        families = Map.copyOf(discoveredFamilies);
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
     * Queues a one-way notification for any connected UI (Dashboard, Companion) and returns
     * immediately. Automatically attributes the enclosing Run UUID when called inside a Run.
     */
    public void notifyOwner(String message) {
        enqueueNotification(message, null);
    }

    /**
     * Queues a question for any connected UI and blocks only the calling thread until the owner
     * replies (other Runs continue concurrently). Survives frontend disconnect/reconnect.
     * Shutdown cancels pending questions and prevents new ones from waiting.
     */
    public String askOwner(String message) {
        var reply = new CompletableFuture<String>();
        UUID id = enqueueNotification(message, reply);
        try {
            return reply.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(interrupted);
        } catch (ExecutionException failure) {
            throw new RuntimeException(failure.getCause());
        } finally {
            synchronized (notifications) {
                notifications.remove(id);
            }
        }
    }

    private UUID enqueueNotification(String message, CompletableFuture<String> reply) {
        var id = UUID.randomUUID();
        var runId = executor == null ? null : executor.currentRunId();
        synchronized (notifications) {
            if (!notificationsOpen) {
                if (reply != null) throw new CancellationException("Core is not accepting owner questions.");
                return null;
            }
            notifications.put(id, new PendingNotification(
                new Notification(id, runId, message, reply != null, Instant.now()), reply));
        }
        return id;
    }

    List<Notification> getNotifications() {
        synchronized (notifications) {
            return notifications.values().stream()
                .map(PendingNotification::notification)
                .sorted(Comparator.comparing(Notification::createdAt))
                .toList();
        }
    }

    void respondNotification(UUID id, String answer) {
        synchronized (notifications) {
            var pending = notifications.remove(id);
            if (pending != null && pending.reply() != null) {
                pending.reply().complete(answer);
            }
        }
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
