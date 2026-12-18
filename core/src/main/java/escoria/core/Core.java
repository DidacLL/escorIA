package escoria.core;

import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import io.github.classgraph.ClassGraph;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.type.TypeFactory;

public class Core {

    private static final Logger logger = Logger.getLogger(Core.class.getName());

    private final Map<Class<? extends Operation<?, ?>>, JavaType> operations =
        new HashMap<>();

    private RunExecutor executor;
    private RoutineCompiler routineCompiler;
    private Database database;
    private CoreServer server;

    public static void main(String[] args);

    public void start() {
        // Construct and open database.
        executor = new RunExecutor(this);
        // Construct RoutineCompiler with the compiled-class directory.
        // Include compiled Routines in the startup classpath.

        discoverOperations();

        // Start server.
        resumeInterruptedRuns();
    }

    public void stop();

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
        }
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

    public void saveCheckpoint() {
        executor.saveCheckpoint();
    }

    // Active Run only; historical information is read from Database.
    public Run getRun(UUID id) {
        return executor.getRun(id);
    }

    public RoutineCompiler getRoutineCompiler() {
        return routineCompiler;
    }

    public Database getDatabase() {
        return database;
    }

}
