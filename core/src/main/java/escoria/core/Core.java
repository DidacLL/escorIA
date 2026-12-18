package escoria.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.SimpleFormatter;
import java.util.logging.Logger;

import escoria.protocol.ApplicationPaths;

import io.github.classgraph.ClassGraph;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.type.TypeFactory;

public class Core {

    private static final Logger logger = Logger.getLogger(Core.class.getName());

    private final Map<Class<? extends Operation<?, ?>>, JavaType> operations =
        new HashMap<>();

    private final Map<Class<?>, JavaType> families = new HashMap<>();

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

        database = new Database(this, directory.resolve("escoria.db"));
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
        var typeFactory = TypeFactory.defaultInstance();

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

                operations.put(
                    type,
                    typeFactory.constructType(type)
                        .findSuperType(Operation.class)
                );
            }

            for (var candidate : scan.getClassesImplementing(Family.class.getName())) {
                if (!candidate.isInterface()) continue;

                var family = candidate.loadClass();

                for (var parent : family.getInterfaces()) {
                    if (parent == Family.class) {
                        families.put(
                            family,
                            typeFactory.constructType(family)
                                .findSuperType(Family.class)
                        );
                        break;
                    }
                }
            }
        }
    }

    public Map<Class<?>, JavaType> getFamilies() {
        return Map.copyOf(families);
    }

    public Map<Class<? extends Operation<?, ?>>, JavaType> getOperations() {
        return Map.copyOf(operations);
    }

    public <I, O> UUID run(Operation<I, O> operation, I input) {
        return executor.run(operation, input);
    }

    public <I, O> UUID run(Class<? extends Operation<I, O>> type, I input) {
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
