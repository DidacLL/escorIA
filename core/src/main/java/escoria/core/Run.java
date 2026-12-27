package escoria.core;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Single execution of an {@link Operation}.
 *
 * <p>{@code Run} owns all per-execution state: its UUID, optional {@code callerId}, Operation
 * instance, input, intermediate outputs, final output, execution thread, timestamps, failure and
 * latest checkpoint. Keeping this state on {@code Run} keeps {@code Operation} agnostic to
 * executions and lets callers obtain results directly from memory via {@link #await()} without
 * touching SQLite or JSON.
 *
 * <p>{@code Run} is intentionally non-generic so Routine authors and {@link RunExecutor} work with
 * plain Java without parameterized Run types; {@link #await()} and {@link #getOutput()} infer the
 * expected type from the call site. Do not store a {@code Run} in a checkpoint; store
 * {@link #getId()} (a plain {@link UUID}) whenever a cross-session reference is needed.
 */
public class Run {
    private final UUID id;
    private final String callerId;
    private final Operation<?, ?> operation;
    private final Object input;

    private final List<Object> intermediateOutputs = new ArrayList<>();
    private volatile Object output;

    // Set by RunExecutor.start() before publishing the Run to runs or starting it.
    volatile Thread thread;

    /** Entry index and ordered retained values saved by a {@link ResumableRoutine}. */
    record Checkpoint(int position, Object[] values) {}

    private volatile Checkpoint checkpoint;

    private volatile Instant startedAt;
    private volatile Instant finishedAt;
    private volatile Throwable exception;
    private final boolean suppressFinishEvent;

    /** Creates a fresh Run with a new UUID and optional caller identifier. */
    Run(Operation<?, ?> operation, Object input, String callerId) {
        this(UUID.randomUUID(), callerId, operation, input, null, List.of(), null, false);
    }

    Run(Operation<?, ?> operation, Object input, String callerId, boolean suppressFinishEvent) {
        this(UUID.randomUUID(), callerId, operation, input, null, List.of(), null, suppressFinishEvent);
    }

    /** Creates a Run (used directly for fresh runs and for startup recovery under an existing UUID). */
    Run(
        UUID id, String callerId, Operation<?, ?> operation, Object input,
        Instant startedAt, List<?> intermediateOutputs, Checkpoint checkpoint
    ) {
        this(id, callerId, operation, input, startedAt, intermediateOutputs, checkpoint, false);
    }

    private Run(
        UUID id, String callerId, Operation<?, ?> operation, Object input,
        Instant startedAt, List<?> intermediateOutputs, Checkpoint checkpoint, boolean suppressFinishEvent
    ) {
        this.id = id;
        this.callerId = callerId;
        this.operation = operation;
        this.input = input;
        this.startedAt = startedAt;
        this.checkpoint = checkpoint;
        this.intermediateOutputs.addAll(intermediateOutputs);
        this.suppressFinishEvent = suppressFinishEvent;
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
            if (operation instanceof ResumableRoutine<I, O> resumable) {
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

    /** Who initiated this Run (frontend label or calling Run's UUID), or {@code null} if unspecified. */
    public String getCallerId() {
        return callerId;
    }

    public Operation<?, ?> getOperation() {
        return operation;
    }

    public Object getInput() {
        return input;
    }

    /** Returns the final output directly from memory, inferring {@code O} from the call site. */
    @SuppressWarnings("unchecked")
    public <O> O getOutput() {
        return (O) output;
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

    Checkpoint getCheckpoint() {
        return checkpoint;
    }

    /**
     * Blocks the calling thread until this Run finishes, rethrows any failure, and returns
     * the final output directly from memory (zero SQLite, zero JSON, zero reflection),
     * inferring {@code O} from the call site.
     */
    // TODO: Consider bounded waiting (timeout / cancellation) if real Operations or Routines need it.
    @SuppressWarnings("unchecked")
    public <O> O await() {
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
        return (O) output;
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

    boolean suppressesFinishEvent() {
        return suppressFinishEvent;
    }

    /** Interrupts this Run's thread if it is still active. */
    public void stop() {
        Thread current = thread;
        if (current != null && finishedAt == null) {
            current.interrupt();
        }
    }
}
