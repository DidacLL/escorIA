package escoria.core;

import java.io.IOException;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import escoria.protocol.ApplicationPaths;

import io.github.classgraph.ClassGraph;

public class Core {

    private static final Logger logger = Logger.getLogger(Core.class.getName());

    public record OperationInfo(
        Class<? extends Operation<?, ?>> type,
        Class<?> inputType,
        Class<?> outputType
    ) {}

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

    public void start() throws IOException {
        Path directory = ApplicationPaths.ROOT;
        Path classes = ApplicationPaths.CLASSES;
        Path logs = ApplicationPaths.LOGS;

        Files.createDirectories(ApplicationPaths.CONFIGURATION);
        Files.createDirectories(ApplicationPaths.INFORMATION);
        Files.createDirectories(classes);
        Files.createDirectories(logs);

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

    public void stop() {
        server.stop();
        database.close();
    }

    private void resumeInterruptedRuns() {
        for (var saved : database.getInterruptedRunsWithCheckpoint()) {
            try {
                executor.resume(saved);
            } catch (RuntimeException failure) {
                logger.log(Level.WARNING, "Cannot resume Run " + saved.id(), failure);
            }
        }
    }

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

    private static OperationInfo resolveOperation(Class<? extends Operation<?, ?>> type) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            if (current.getGenericSuperclass() instanceof ParameterizedType pt
                && (pt.getRawType() == Operation.class || pt.getRawType() == ResumableOperation.class)) {
                Type[] args = pt.getActualTypeArguments();
                if (args[0] instanceof Class<?> in && args[1] instanceof Class<?> out) {
                    return new OperationInfo(type, in, out);
                }
            }
        }

        // Subclass of a custom generic base: inspect the concrete execute signature.
        for (var method : type.getMethods()) {
            if (!method.isBridge() && !method.isSynthetic()
                && method.getName().equals("execute")
                && (method.getParameterCount() == 2 || method.getParameterCount() == 5)) {
                Type[] params = method.getGenericParameterTypes();
                Type ret = method.getGenericReturnType();
                if (params[0] instanceof Class<?> in && ret instanceof Class<?> out) {
                    return new OperationInfo(type, in, out);
                }
            }
        }

        throw new IllegalStateException(
            "Operation input and output types must be concrete classes: " + type.getName()
        );
    }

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

    public Map<String, FamilyInfo> getFamilies() {
        return Map.copyOf(families);
    }

    public Map<String, OperationInfo> getOperations() {
        return Map.copyOf(operations);
    }

    public <I, O> Run run(Operation<I, O> operation, I input) {
        return executor.run(operation, input);
    }

    public <I, O> Run run(Class<? extends Operation<I, O>> type, I input) {
        return executor.run(type, input);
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
