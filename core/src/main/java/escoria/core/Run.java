package escoria.core;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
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
    private static final Logger logger = Logger.getLogger(Run.class.getName());

    private record Published(Object value, Object recorded) {}

    private final UUID id;
    private final String callerId;
    private final Operation<?, ?> operation;
    private final Object input;
    private final Object recordedInput;
    private volatile Object recordedOutput;
    private volatile Throwable recordingFailure;

    private final List<Published> intermediateOutputs = new ArrayList<>();
    private volatile Object output;

    private final CountDownLatch completed = new CountDownLatch(1);
    private final Object threadLock = new Object();

    // Attached while executing on a RunExecutor worker thread; cleared before completion signal.
    private volatile Thread thread;
    private boolean stopRequested;

    /** Entry index and ordered retained values saved by a {@link ResumableRoutine}. */
    record Checkpoint(int position, Object[] values) {}

    private volatile Checkpoint checkpoint;

    private volatile Instant startedAt;
    private volatile Instant finishedAt;
    private volatile Throwable exception;

    /** Creates a fresh Run with a new UUID and optional caller identifier. */
    Run(Operation<?, ?> operation, Object input, String callerId) {
        this(UUID.randomUUID(), callerId, operation, input, null, List.of(), null);
    }

    /** Creates a Run (used directly for fresh runs and for startup recovery under an existing UUID). */
    Run(
        UUID id, String callerId, Operation<?, ?> operation, Object input,
        Instant startedAt, List<?> intermediateOutputs, Checkpoint checkpoint
    ) {
        this.id = id;
        this.callerId = callerId;
        this.operation = operation;
        this.input = input;
        this.recordedInput = captureValue(input, "input");
        this.startedAt = startedAt;
        this.checkpoint = checkpoint;
        for (Object value : intermediateOutputs) {
            this.intermediateOutputs.add(new Published(value, captureValue(value, "intermediate output")));
        }
    }

    /** Entry point invoked on the Run's pooled platform thread by {@link RunExecutor}. */
    CompletableFuture<Void> execute() {
        return execute(operation, null);
    }

    /** Entry point invoked by {@link RunExecutor} with an optional callback once {@code startedAt} is set. */
    CompletableFuture<Void> execute(Runnable onStarted) {
        return execute(operation, onStarted);
    }

    // Wildcard-capture bridge so Operation<I, O> receives its typed Consumer<O> cleanly.
    @SuppressWarnings("unchecked")
    private <I, O> CompletableFuture<Void> execute(Operation<I, O> operation, Runnable onStarted) {
        var database = operation.core.getDatabase();

        Consumer<O> publish = value -> {
            // Keep list insertion and async DB submission atomic so positions stay ordered.
            synchronized (intermediateOutputs) {
                Object captured = captureValue(value, "intermediate output");
                intermediateOutputs.add(new Published(value, captured));
                trackRecording(database.recordIntermediateOutput(
                    id,
                    intermediateOutputs.size() - 1,
                    captured
                ));
            }
        };

        // On recovery, startedAt is already populated from the original database row.
        if (startedAt == null) {
            startedAt = Instant.now();
            trackRecording(database.recordRun(this));
        }
        if (onStarted != null) {
            onStarted.run();
        }

        try {
            I typedInput = (I) input;
            if (operation instanceof ResumableRoutine<I, O> resumable) {
                var entry = checkpoint;
                if (entry != null) {
                    // Startup recovery hands the previously restored Java values to the Routine.
                    // Keep the separately captured checkpoint for observation and recording.
                    captureCheckpoint(entry.position(), entry.values());
                }

                output = resumable.execute(
                    typedInput, publish,
                    entry == null ? 0 : entry.position(),
                    entry == null ? null : entry.values(),
                    (position, values) -> {
                        if (captureCheckpoint(position, values)) {
                            trackRecording(database.saveCheckpoint(id, checkpoint));
                        }
                    }
                );
            } else {
                output = operation.execute(typedInput, publish);
            }
        } catch (Throwable failure) {
            exception = failure;
        } finally {
            recordedOutput = captureValue(output, "output");
            finishedAt = Instant.now();
        }
        return database.finishRun(this).thenRun(() -> {
            if (recordingFailure != null) {
                throw new CompletionException(recordingFailure);
            }
        });
    }

    private Object captureValue(Object value, String field) {
        try {
            return Database.captureValue(value);
        } catch (RuntimeException | StackOverflowError failure) {
            recordingFailure = failure;
            logger.log(Level.WARNING, "Cannot capture Run " + field + " for " + id, failure);
            return null;
        }
    }

    private boolean captureCheckpoint(int position, Object[] values) {
        try {
            checkpoint = new Checkpoint(position, Database.captureCheckpointValues(values));
            return true;
        } catch (RuntimeException | StackOverflowError failure) {
            recordingFailure = failure;
            logger.log(Level.WARNING, "Cannot capture Run checkpoint for " + id, failure);
            return false;
        }
    }

    private void trackRecording(CompletableFuture<Void> future) {
        future.whenComplete((ignored, failure) -> {
            if (failure != null) {
                recordingFailure = failure;
            }
        });
    }

    void attachThread(Thread thread) {
        synchronized (threadLock) {
            this.thread = thread;
            if (stopRequested) {
                thread.interrupt();
            }
        }
    }

    void detachThreadAndComplete() {
        synchronized (threadLock) {
            this.thread = null;
        }
        // Clear any interrupt delivered before detachment so it never leaks to the next pooled Run.
        Thread.interrupted();
        completed.countDown();
    }

    boolean isCompleted() {
        return completed.getCount() == 0;
    }

    boolean awaitCompletion(long millis) throws InterruptedException {
        return completed.await(millis, TimeUnit.MILLISECONDS);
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

    Object getRecordedInput() {
        return recordedInput;
    }

    Object getRecordedOutput() {
        return recordedOutput;
    }

    /** Returns the final output directly from memory, inferring {@code O} from the call site. */
    @SuppressWarnings("unchecked")
    public <O> O getOutput() {
        return (O) output;
    }

    /** Returns a snapshot of intermediate outputs published so far in memory. */
    public List<Object> getIntermediateOutputs() {
        synchronized (intermediateOutputs) {
            var result = new ArrayList<Object>(intermediateOutputs.size());
            for (Published published : intermediateOutputs) {
                result.add(published.value());
            }
            return result;
        }
    }

    List<Object> getRecordedIntermediateOutputs() {
        synchronized (intermediateOutputs) {
            var result = new ArrayList<Object>(intermediateOutputs.size());
            for (Published published : intermediateOutputs) {
                result.add(published.recorded());
            }
            return result;
        }
    }

    public Thread getThread() {
        return thread;
    }

    /**
     * Requests interruption of this Run's execution thread if it is still active.
     *
     * <p>Uses ordinary Java thread interruption ({@link Thread#interrupt()}). Cooperative
     * Operations and Routines observe the interrupt flag or {@link InterruptedException},
     * clean up and exit normally. Does not affect unrelated Runs.
     *
     * @return {@code true} if the Run was still active and interruption was requested,
     *         {@code false} if the Run had already finished
     */
    public boolean stop() {
        synchronized (threadLock) {
            if (finishedAt != null || isCompleted()) {
                return false;
            }
            stopRequested = true;
            if (thread != null) {
                thread.interrupt();
            }
            return true;
        }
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
            completed.await();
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
}
