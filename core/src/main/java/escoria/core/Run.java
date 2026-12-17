package escoria.core;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public class Run {
    private final UUID id;
    private final Operation<?, ?> operation;

    Thread thread;
    private Consumer<?> consumer;

    private volatile Instant startedAt;
    private volatile Instant finishedAt;
    private volatile Throwable exception;

    <I, O> Run(Operation<I, O> operation, I input) {
        this(UUID.randomUUID(), operation, input, null, List.of());
    }

    <I, O> Run(
        UUID id, Operation<I, O> operation, I input,
        Instant startedAt, List<O> intermediateOutputs
    ) {
        this.id = id;
        this.operation = operation;
        this.startedAt = startedAt;
        operation.input = input;
        operation.output = null;
        operation.intermediateOutputs.clear();
        operation.intermediateOutputs.addAll(intermediateOutputs);
    }

    void execute() {
        execute(operation);
    }

    private <I, O> void execute(Operation<I, O> operation) {
        var database = operation.core.getDatabase();

        Consumer<O> publish = value -> {
            synchronized (operation) {
                operation.intermediateOutputs.add(value);
                database.recordIntermediateOutput(
                    id,
                    operation.intermediateOutputs.size() - 1,
                    value
                );
            }
        };

        consumer = publish;
        if (startedAt == null) {
            startedAt = Instant.now();
            database.recordRun(this);
        }

        try {
            operation.output = operation.execute(operation.input, publish);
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

    public Thread getThread() {
        return thread;
    }

    // TODO: Review interruption handling for use within Operation.execute().
    public void await() throws InterruptedException {
        thread.join();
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
