package escoria.protocol;

import java.time.Instant;
import java.util.UUID;

/**
 * Lightweight Run metadata for continuous activity observation and history lists, avoiding
 * serialization of computational inputs, outputs and checkpoints.
 *
 * <p>Use {@link CoreClient#getRun(UUID)} to retrieve full computational values ({@link RunDTO})
 * when inspecting a specific Run.
 *
 * @param id             unique Run identifier
 * @param callerId       who initiated this Run (frontend label or calling Run's UUID), or {@code null}
 * @param operationClass fully qualified class name of the executed Operation
 * @param startedAt      timestamp when execution began, or {@code null} briefly before the thread starts
 * @param finishedAt     timestamp when execution ended, or {@code null} while running or if interrupted
 * @param failed         whether {@code execute} threw an exception
 */
public record RunSummary(
    UUID id,
    String callerId,
    String operationClass,
    Instant startedAt,
    Instant finishedAt,
    boolean failed
) {}
