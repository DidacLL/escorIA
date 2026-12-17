package escoria.core;

import java.time.Instant;
import java.util.UUID;

public class Run {
    private final UUID id;
    private final Operation<?, ?> operation;
    private final Thread thread;

    private Instant startedAt;
    private Instant finishedAt;
    private Throwable exception;
}
