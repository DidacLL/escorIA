package escoria.core;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;

public class Run {
    private final UUID id;
    private final Operation<?, ?> operation;
    private final Thread thread;
    private final Consumer<?> consumer;

    Instant startedAt;
    Instant finishedAt;
    Throwable exception;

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

    public UUID getId();
    public Operation<?, ?> getOperation();
    public Thread getThread();
    public Instant getStartedAt();
    public Instant getFinishedAt();
    public Throwable getException();
}
