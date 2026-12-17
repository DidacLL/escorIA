package escoria.protocol;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

public record RunDTO(
    UUID id,
    String operationClass,
    JsonNode input,
    List<JsonNode> intermediateOutputs,
    JsonNode output,
    Instant startedAt,
    Instant finishedAt,
    String exception,
    Integer checkpointPosition,
    JsonNode checkpointValues
) {}
