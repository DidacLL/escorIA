package escoria.protocol;

import tools.jackson.databind.JsonNode;

/** Named event emitted to Core to fire matching enabled {@code EventTrigger}s. */
public record EventEmission(
    String name,
    JsonNode payload
) {}
