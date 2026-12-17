package escoria.protocol;

import tools.jackson.databind.JsonNode;

public record Response(
    JsonNode result,
    String error
) {}
