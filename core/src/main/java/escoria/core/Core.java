package escoria.core;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Core {
    private Set<Class<? extends Operation<?, ?>>> operations;
    private Map<UUID, Run> activeRuns;
    private Database database;
    private CoreServer server;

    public static void main(String[] args);

    // Open database, discover Operation classes,
    // start server and wake interrupted Runs supporting continuation.
    public void start();

    public void stop();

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
