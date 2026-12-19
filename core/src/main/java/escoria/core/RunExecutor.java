package escoria.core;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import escoria.protocol.RunDTO;

/**
 * Manages Run threads, the flat collection of currently active Runs, and startup recovery.
 *
 * <p>Each Run executes on its own ordinary platform thread under OS scheduling and is removed
 * from {@code activeRuns} as soon as computation ends (independently of pending SQLite writes).
 * Callers holding the returned {@link Run} keep direct in-memory access to its output until GC.
 */
class RunExecutor {

    private final Core core;

    private final Map<UUID, Run> activeRuns =
        new ConcurrentHashMap<>();

    RunExecutor(Core core) {
        this.core = core;
    }

    /** Constructs a fresh instance of {@code type} via its {@code (Core)} constructor and runs it. */
    <I, O> Run run(Class<? extends Operation<I, O>> type, I input) {
        return run(constructOperation(type), input);
    }

    /** Starts a new Run on an existing Operation instance. */
    <I, O> Run run(Operation<I, O> operation, I input) {
        return start(new Run(operation, input));
    }

    /** Untyped entry point used by {@link CoreEndpoints} after decoding JSON input to the concrete class. */
    Run runRaw(Class<? extends Operation<?, ?>> type, Object input) {
        return start(new Run(constructOperation(type), input));
    }

    /** Waits for active Runs, including Runs started by ongoing computation. */
    void awaitCompletion() {
        boolean interrupted = false;

        while (!activeRuns.isEmpty()) {
            for (Run run : activeRuns.values()) {
                while (true) {
                    try {
                        run.getThread().join();
                        break;
                    } catch (InterruptedException exception) {
                        interrupted = true;
                    }
                }
            }
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private Run start(Run run) {
        UUID id = run.getId();

        run.thread = new Thread(() -> {
            try {
                run.execute();
            } finally {
                activeRuns.remove(id);
            }
        });

        activeRuns.put(id, run);

        try {
            run.thread.start();
        } catch (RuntimeException | Error failure) {
            activeRuns.remove(id);
            throw failure;
        }

        return run;
    }

    /** Invokes the required public {@code Operation(Core)} constructor for class-based runs and recovery. */
    private <T extends Operation<?, ?>> T constructOperation(Class<T> type) {
        try {
            return type.getConstructor(Core.class).newInstance(core);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalArgumentException(
                "Cannot construct " + type.getName(), failure
            );
        }
    }

    /**
     * Reconstructs and restarts an interrupted {@link ResumableOperation} under its original UUID.
     * Only invoked at Core startup for database rows that have a recorded checkpoint.
     */
    void resume(RunDTO saved) {
        var info = core.getOperations().get(saved.operationClass());
        if (info == null) {
            throw new IllegalArgumentException(
                "Unknown Operation: " + saved.operationClass()
            );
        }

        if (!ResumableOperation.class.isAssignableFrom(info.type())) {
            throw new IllegalStateException(
                "Operation does not support continuation: " + saved.operationClass()
            );
        }

        var database = core.getDatabase();
        var checkpoint = database.restoreCheckpoint(saved.checkpoint());
        var operation = constructOperation(info.type());
        Object input = database.restoreValue(saved.input(), info.inputType());
        List<Object> outputs = saved.intermediateOutputs().stream()
            .map(value -> (Object) database.restoreValue(value, info.outputType()))
            .toList();

        start(new Run(saved.id(), operation, input, saved.startedAt(), outputs, checkpoint));
    }

    List<Run> getActiveRuns() {
        return List.copyOf(activeRuns.values());
    }

    Run getRun(UUID id) {
        return activeRuns.get(id);
    }
}
