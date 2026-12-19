package escoria.protocol;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

/**
 * Persisted and wire representation of a Run, used for inspection, communication and startup recovery.
 *
 * <p>Computational values are kept as raw {@link JsonNode} trees so frontends and SQLite reads
 * never need to load or instantiate the Operation class just to display Run history.
 *
 * @param id                  unique Run identifier
 * @param callerId            who initiated this Run (e.g. {@code "dashboard"}, {@code "companion"}, another Run's UUID), or {@code null}
 * @param operationClass      fully qualified class name of the executed Operation
 * @param input               recorded input value as JSON
 * @param intermediateOutputs recorded intermediate outputs in publication order
 * @param output              recorded final output as JSON (null while running or on failure)
 * @param startedAt           timestamp when execution began
 * @param finishedAt          timestamp when execution ended (null if still running or interrupted)
 * @param exception           failure string if {@code execute} threw, otherwise {@code null}
 * @param checkpoint          last saved checkpoint payload as JSON, or {@code null}
 */
public record RunDTO(
    UUID id,
    String callerId,
    String operationClass,
    JsonNode input,
    List<JsonNode> intermediateOutputs,
    JsonNode output,
    Instant startedAt,
    Instant finishedAt,
    String exception,
    JsonNode checkpoint
) {
    public RunDTO {
        if (input != null && input.isNull()) input = null;
        if (output != null && output.isNull()) output = null;
        if (checkpoint != null && checkpoint.isNull()) checkpoint = null;
    }
}
