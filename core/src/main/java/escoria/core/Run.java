package escoria.core;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Single execution of an {@link Operation}.
 *
 * <p>{@code Run} owns all per-execution state: its UUID, Operation instance, input, intermediate
 * outputs, final output, execution thread, timestamps, failure and latest checkpoint. Keeping this
 * state on {@code Run} keeps {@code Operation} reusable and lets callers obtain results directly
 * from memory via {@link #await()} without touching SQLite or JSON.
 *
 * <p>{@code Run} is intentionally non-generic so Routine authors and {@link RunExecutor} work with
 * plain Java without parameterized Run types. Do not store a {@code Run} in a checkpoint; store
 * {@link #getId()} (a plain {@link UUID}) whenever a cross-session reference is needed.
 */
public class Run {
    private final UUID id;
    private final Operation<?, ?> operation;
    private final Object input;

    private final List<Object> intermediateOutputs = new ArrayList<>();
    private volatile Object output;

    // Set by RunExecutor.start() before publishing the Run to activeRuns or returning it.
    volatile Thread thread;

    /** Entry index and ordered retained values saved by a {@link ResumableOperation}. */
    record Checkpoint(int position, Object[] values) {}

    private Checkpoint checkpoint;

    private volatile Instant startedAt;
    private volatile Instant finishedAt;
    private volatile Throwable exception;

    /** Creates a fresh Run with a new UUID. */
    Run(Operation<?, ?> operation, Object input) {
        this(UUID.randomUUID(), operation, input, null, List.of(), null);
    }

    /** Creates a Run (used directly for fresh runs and for startup recovery under an existing UUID). */
    Run(
        UUID id, Operation<?, ?> operation, Object input,
        Instant startedAt, List<?> intermediateOutputs, Checkpoint checkpoint
    ) {
        this.id = id;
        this.operation = operation;
        this.input = input;
        this.startedAt = startedAt;
        this.checkpoint = checkpoint;
        this.intermediateOutputs.addAll(intermediateOutputs);
    }

    /** Entry point invoked on the Run's platform thread by {@link RunExecutor}. */
    void execute() {
        execute(operation);
    }

    // Wildcard-capture bridge so Operation<I, O> receives its typed Consumer<O> cleanly.
    @SuppressWarnings("unchecked")
    private <I, O> void execute(Operation<I, O> operation) {
        var database = operation.core.getDatabase();

        Consumer<O> publish = value -> {
            // Keep list insertion and async DB submission atomic so positions stay ordered.
            synchronized (intermediateOutputs) {
                intermediateOutputs.add(value);
                database.recordIntermediateOutput(
                    id,
                    intermediateOutputs.size() - 1,
                    value
                );
            }
        };

        // On recovery, startedAt is already populated from the original database row.
        if (startedAt == null) {
            startedAt = Instant.now();
            database.recordRun(this);
        }

        try {
            I typedInput = (I) input;
            if (operation instanceof ResumableOperation<I, O> resumable) {
                var entry = checkpoint;

                output = resumable.execute(
                    typedInput, publish,
                    entry == null ? 0 : entry.position(),
                    entry == null ? null : entry.values(),
                    (position, values) -> {
                        checkpoint = new Checkpoint(position, values);
                        database.saveCheckpoint(id, checkpoint);
                    }
                );
            } else {
                output = operation.execute(typedInput, publish);
            }
        } catch (Throwable failure) {
            exception = failure;
        } finally {
            finishedAt = Instant.now();
            database.finishRun(this);
        }
    }

    public UUID getId() {
        return id;
    }

    public Operation<?, ?> getOperation() {
        return operation;
    }

    public Object getInput() {
        return input;
    }

    public Object getOutput() {
        return output;
    }

    /** Returns a snapshot of intermediate outputs published so far in memory. */
    public List<Object> getIntermediateOutputs() {
        synchronized (intermediateOutputs) {
            return new ArrayList<>(intermediateOutputs);
        }
    }

    public Thread getThread() {
        return thread;
    }

    /**
     * Blocks the calling thread until this Run finishes, rethrows any failure, and returns
     * the final output directly from memory (zero SQLite, zero JSON, zero reflection).
     */
    // TODO: Consider bounded waiting (timeout / cancellation) if real Operations or Routines need it.
    public Object await() {
        try {
            thread.join();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(interrupted);
        }
        if (exception != null) {
            if (exception instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (exception instanceof Error error) {
                throw error;
            }
            throw new RuntimeException(exception);
        }
        return output;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public Throwable getException() {
        return exception;
    }
}
