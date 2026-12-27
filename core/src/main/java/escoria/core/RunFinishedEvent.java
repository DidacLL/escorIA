package escoria.core;

import java.util.UUID;

/** Immutable value record emitted on {@code core.run.finished} when a Run completes. */
public record RunFinishedEvent(
    UUID runId,
    String callerId,
    String operationClass,
    boolean failed
) {}
