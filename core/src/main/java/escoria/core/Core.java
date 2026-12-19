package escoria.core;

import java.io.IOException;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import escoria.protocol.ApplicationPaths;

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

    private final Map<String, OperationInfo> operations = new HashMap<>();
    private final Map<String, FamilyInfo> families = new HashMap<>();

    private RunExecutor executor;
    private RoutineCompiler routineCompiler;
    private Database database;
    private CoreServer server;

    public static void main(String[] args) throws IOException {
        var core = new Core();
        core.start();

        Runtime.getRuntime().addShutdownHook(
            new Thread(core::stop)
        );
    }

    /** Initializes storage, logging, discovery, crash recovery and the local TCP server. */
    public void start() throws IOException {
        Path directory = ApplicationPaths.ROOT;
        Path classes = ApplicationPaths.CLASSES;
        Path logs = ApplicationPaths.LOGS;

        Files.createDirectories(ApplicationPaths.CONFIGURATION);
        Files.createDirectories(ApplicationPaths.INFORMATION);
        Files.createDirectories(classes);
        Files.createDirectories(logs);

        // Append ordinary java.util.logging output to files the Dashboard can read directly.
        var handler = new FileHandler(
            logs.resolve("core-%u.log").toString(),
            true
        );
        handler.setFormatter(new SimpleFormatter());
        Logger.getLogger("").addHandler(handler);

        database = new Database(directory.resolve("escoria.db"));
        database.open();

        executor = new RunExecutor(this);
        routineCompiler = new RoutineCompiler(this, classes);

        discoverOperations();

        resumeInterruptedRuns();

        server = new CoreServer(this);
        server.start();
    }

    /** Stops frontend requests, awaits active computation and drains pending database writes. */
    public void stop() {
        if (server != null) {
            server.stop();
        }
        if (executor != null) {
            executor.awaitCompletion();
        }
        if (database != null) {
            database.close();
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
        try (var scan = new ClassGraph()
            .enableClassInfo()
            .ignoreClassVisibility()
            .scan()) {

            for (var candidate : scan
                .getSubclasses(Operation.class.getName())
                .loadClasses()) {

                if (Modifier.isAbstract(candidate.getModifiers())) {
                    continue;
                }

                @SuppressWarnings("unchecked")
                var type = (Class<? extends Operation<?, ?>>) candidate;

                try {
                    operations.put(type.getName(), resolveOperation(type));
                } catch (IllegalStateException failure) {
                    logger.log(Level.WARNING, failure.getMessage());
                }
            }

            for (var candidate : scan.getClassesImplementing(Family.class.getName())) {
                if (!candidate.isInterface()) {
                    continue;
                }

                var family = candidate.loadClass();
                try {
                    var info = resolveFamily(family);
                    if (info != null) {
                        families.put(family.getName(), info);
                    }
                } catch (IllegalStateException failure) {
                    logger.log(Level.WARNING, failure.getMessage());
                }
            }
        }
    }

    /**
     * Extracts the concrete {@code (I, O)} classes of an Operation by walking its superclass chain
     * until {@code Operation<I, O>}, {@code Routine<I, O>} or {@code ResumableRoutine<I, O>}.
     *
     * <p>Rejects parameterized top-level types (e.g. {@code List<String>}); Operations use simple
     * types, arrays, {@code Void}, or plain {@code record}s so discovery, JSON conversion and
     * Routine source generation stay on plain {@code Class<?>}.
     */
    private static OperationInfo resolveOperation(Class<? extends Operation<?, ?>> type) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            if (current.getGenericSuperclass() instanceof ParameterizedType pt
                && (pt.getRawType() == Operation.class
                    || pt.getRawType() == Routine.class
                    || pt.getRawType() == ResumableRoutine.class)) {
                Type[] args = pt.getActualTypeArguments();
                if (args[0] instanceof Class<?> in && args[1] instanceof Class<?> out) {
                    return new OperationInfo(type, in, out);
                }
            }
        }

        throw new IllegalStateException(
            "Operation input and output types must be concrete classes: " + type.getName()
        );
    }

    /**
     * Extracts the concrete {@code (I, O)} classes from an interface directly extending
     * {@code Family<I, O>}. Returns {@code null} if {@code family} does not directly extend
     * {@code Family}.
     */
    private static FamilyInfo resolveFamily(Class<?> family) {
        for (Type iface : family.getGenericInterfaces()) {
            if (iface instanceof ParameterizedType pt && pt.getRawType() == Family.class) {
                Type[] args = pt.getActualTypeArguments();
                if (args[0] instanceof Class<?> in && args[1] instanceof Class<?> out) {
                    return new FamilyInfo(family, in, out);
                }
                throw new IllegalStateException(
                    "Family input and output types must be concrete classes: " + family.getName()
                );
            }
        }
        return null;
    }

    /** Discovered Family interfaces keyed by fully qualified name. */
    public Map<String, FamilyInfo> getFamilies() {
        return Map.copyOf(families);
    }

    /** Discovered concrete Operation classes keyed by fully qualified name. */
    public Map<String, OperationInfo> getOperations() {
        return Map.copyOf(operations);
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

    RunExecutor getRunExecutor() {
        return executor;
    }

    public RoutineCompiler getRoutineCompiler() {
        return routineCompiler;
    }

    public Database getDatabase() {
        return database;
    }
}
