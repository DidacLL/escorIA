package escoria.core;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public class Run {
    private final UUID id;
    private final Operation<?, ?> operation;
    private final Object input;

    private final List<Object> intermediateOutputs = new ArrayList<>();
    private volatile Object output;

    volatile Thread thread;

    record Checkpoint(int position, Object[] values) {}

    private Checkpoint checkpoint;

    private volatile Instant startedAt;
    private volatile Instant finishedAt;
    private volatile Throwable exception;

    Run(Operation<?, ?> operation, Object input) {
        this(UUID.randomUUID(), operation, input, null, List.of(), null);
    }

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

    void execute() {
        execute(operation);
    }

    @SuppressWarnings("unchecked")
    private <I, O> void execute(Operation<I, O> operation) {
        var database = operation.core.getDatabase();

        Consumer<O> publish = value -> {
            synchronized (intermediateOutputs) {
                intermediateOutputs.add(value);
                database.recordIntermediateOutput(
                    id,
                    intermediateOutputs.size() - 1,
                    value
                );
            }
        };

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

    public List<Object> getIntermediateOutputs() {
        synchronized (intermediateOutputs) {
            return new ArrayList<>(intermediateOutputs);
        }
    }

    public Thread getThread() {
        return thread;
    }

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
