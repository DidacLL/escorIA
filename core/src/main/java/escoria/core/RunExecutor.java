package escoria.core;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import escoria.protocol.RunDTO;

/**
 * Manages Run threads, the in-memory session Run map, caller attribution and startup recovery.
 *
 * <p>Each Run executes on its own ordinary platform thread under OS scheduling, with its UUID
 * bound to {@link #CURRENT_RUN} (Java 25 {@link ScopedValue}) so nested {@code core.run(...)}
 * calls automatically record the enclosing Run's UUID as {@code callerId} without touching
 * {@link Operation} or {@link Core#run}'s public API.
 *
 * <p>Session Runs remain in {@code runs} after completion so same-session lookups and frontend
 * queries read directly from memory without hitting SQLite or deserializing JSON.
 */
class RunExecutor {

    private static final Logger logger = Logger.getLogger(RunExecutor.class.getName());
    static final Duration DEFAULT_SHUTDOWN_TIMEOUT = Duration.ofSeconds(10);

    // Immutable, auto-scoped binding of the Run currently executing on a Run thread.
    private static final ScopedValue<UUID> CURRENT_RUN = ScopedValue.newInstance();

    private final Core core;

    // TODO: Define a cleanup/eviction criterion for finished, persisted session Runs once real workloads inform memory use.
    private final Map<UUID, Run> runs =
        new ConcurrentHashMap<>();

    RunExecutor(Core core) {
        this.core = core;
    }

    /** Constructs a fresh instance of {@code type} via its {@code (Core)} constructor and runs it. */
    <I, O> Run run(Class<? extends Operation<I, O>> type, I input) {
        return start(new Run(constructOperation(type), input, currentCaller()), true);
    }

    /** Starts a new Run on an existing Operation instance, attributing any enclosing Run as caller. */
    <I, O> Run run(Operation<I, O> operation, I input) {
        return start(new Run(operation, input, currentCaller()), false);
    }

    /** Untyped entry point used by {@link CoreEndpoints} after decoding JSON input to the concrete class. */
    Run runRaw(Class<? extends Operation<?, ?>> type, Object input, String callerId) {
        String caller = callerId == null || callerId.isBlank() ? null : callerId;
        return start(new Run(constructOperation(type), input, caller), true);
    }

    private String currentCaller() {
        return CURRENT_RUN.isBound() ? CURRENT_RUN.get().toString() : null;
    }

    /** Returns the UUID of the Run executing on the current thread, or {@code null} outside a Run. */
    UUID currentRunId() {
        return CURRENT_RUN.isBound() ? CURRENT_RUN.get() : null;
    }

    /**
     * Requests interruption of a single active Run without affecting unrelated Runs.
     *
     * @return {@code true} if the Run was active and interruption was signaled
     */
    boolean stop(UUID id) {
        Run run = runs.get(id);
        return run != null && run.stop();
    }

    /**
     * Interrupts all active Runs and waits up to {@link #DEFAULT_SHUTDOWN_TIMEOUT} for their
     * threads to exit so cooperative looping Routines shut down cleanly without hanging Core.
     */
    void awaitCompletion() {
        stopAll(DEFAULT_SHUTDOWN_TIMEOUT);
    }

    /**
     * Interrupts all active Runs (including any started just before shutdown) and waits up to
     * {@code timeout} for their threads to exit. Logs a warning and returns if any non-cooperative
     * Run thread remains alive past the deadline.
     */
    void stopAll(Duration timeout) {
        boolean interrupted = false;
        long deadlineNanos = System.nanoTime() + Math.max(0L, timeout.toNanos());

        while (true) {
            var running = runs.values().stream()
                .filter(run -> run.getFinishedAt() == null || run.getThread().isAlive())
                .toList();

            if (running.isEmpty()) {
                break;
            }

            for (Run run : running) {
                run.stop();
            }

            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0L) {
                var remainingIds = running.stream().map(Run::getId).toList();
                logger.log(
                    Level.WARNING,
                    "Core shutdown timed out with active Runs still alive: " + remainingIds
                );
                break;
            }

            for (Run run : running) {
                remainingNanos = deadlineNanos - System.nanoTime();
                if (remainingNanos <= 0L) {
                    break;
                }
                long waitMillis = Math.max(1L, Math.min(remainingNanos / 1_000_000L, 100L));
                try {
                    run.getThread().join(waitMillis);
                } catch (InterruptedException exception) {
                    interrupted = true;
                }
            }
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private Run start(Run run, boolean closeOnFinish) {
        UUID id = run.getId();

        run.thread = new Thread(
            () -> ScopedValue.where(CURRENT_RUN, id).run(() -> {
                try {
                    run.execute();
                } finally {
                    if (closeOnFinish && run.getOperation() instanceof AutoCloseable closeable) {
                        try {
                            closeable.close();
                        } catch (Exception ignored) {
                            // Best-effort cleanup of ephemeral Operation resources.
                        }
                    }
                }
            }),
            "run-" + id
        );

        runs.put(id, run);

        try {
            run.thread.start();
        } catch (RuntimeException | Error failure) {
            runs.remove(id);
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
     * Reconstructs and restarts an interrupted {@link ResumableRoutine} under its original UUID
     * and caller identity. Only invoked at Core startup for rows that have a recorded checkpoint.
     */
    void resume(RunDTO saved) {
        var info = core.getOperations().get(saved.operationClass());
        if (info == null) {
            throw new IllegalArgumentException(
                "Unknown Operation: " + saved.operationClass()
            );
        }

        if (!ResumableRoutine.class.isAssignableFrom(info.type())) {
            throw new IllegalStateException(
                "Routine does not support continuation: " + saved.operationClass()
            );
        }

        var database = core.getDatabase();
        var checkpoint = database.restoreCheckpoint(saved.checkpoint());
        var operation = constructOperation(info.type());
        Object input = database.restoreValue(saved.input(), info.inputType());
        List<Object> outputs = saved.intermediateOutputs().stream()
            .map(value -> (Object) database.restoreValue(value, info.outputType()))
            .toList();

        start(new Run(
            saved.id(), saved.callerId(), operation, input,
            saved.startedAt(), outputs, checkpoint
        ), true);
    }

    /** Returns all Runs retained in memory for the current session. */
    List<Run> getRuns() {
        return List.copyOf(runs.values());
    }

    /** Returns the in-memory session Run for {@code id}, or {@code null} if from an earlier session. */
    Run getRun(UUID id) {
        return runs.get(id);
    }
}
