package escoria.protocol;

import tools.jackson.databind.JsonNode;

public record Request(
    String method,
    JsonNode arguments
) {}
