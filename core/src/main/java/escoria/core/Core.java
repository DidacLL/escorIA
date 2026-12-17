package escoria.core;

import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import io.github.classgraph.ClassGraph;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.type.TypeFactory;

public class Core {

    private final Map<Class<? extends Operation<?, ?>>, JavaType> operations =
        new HashMap<>();

    private Map<UUID, Run> activeRuns;
    private Database database;
    private CoreServer server;

    public static void main(String[] args);

    public void start() {
        // Open database.
        // Include compiled Routines in the startup classpath.

        discoverOperations();

        // Start server.
        // Wake interrupted Runs supporting continuation.
    }

    public void stop();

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
        // Assign UUID and retain input in the Operation.
        // Create consumer that collects and records intermediate outputs.
        // Create execution thread and Run.
        // Add Run to activeRuns.
        // Start thread and immediately return UUID.

        // Inside the execution thread:
        // Record starting time.
        // operation.output = operation.execute(input, consumer);
        // Retain any execution exception.
        // Record finishing time.
        // Record final execution information independently.
        // Remove completed Run from activeRuns once its recorded
        // information is available.
    }

    public void saveCheckpoint(int position, Object... values) {
        // Identify the Run associated with the executing thread.
        // Persist the position and retained values through Database.
    }

    public Run getRun(UUID id);

    // Retrieve available outputs by Run ID, including recorded outputs.
    // Wait for final output when requested.
    // Query historical Run information without reconstructing Operations.
}
