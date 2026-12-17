package escoria.protocol;

import tools.jackson.databind.JsonNode;

public record RunRequest(
    String operationClass,
    JsonNode input
) {}
