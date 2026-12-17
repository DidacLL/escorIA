package escoria.core;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;

public class Run {
    private final UUID id;
    private final Operation<?, ?> operation;
    private final Thread thread;
    private final Consumer<?> consumer;

    volatile Instant startedAt;
    volatile Instant finishedAt;
    volatile Throwable exception;

    public Run(
        UUID id,
        Operation<?, ?> operation,
        Thread thread,
        Consumer<?> consumer
    ) {
        this.id = id;
        this.operation = operation;
        this.thread = thread;
        this.consumer = consumer;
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
