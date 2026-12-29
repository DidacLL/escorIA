package escoria.protocol;

import tools.jackson.databind.JsonNode;

/**
 * Envelope for a local-protocol call from a frontend to the Core.
 *
 * @param method    endpoint name dispatched by {@code CoreEndpoints}
 * @param arguments JSON payload for the endpoint, or {@code null} when the method takes no arguments
 */
public record Request(
    String method,
    JsonNode arguments
) {
    public static final String PING = "ping";
    public static final String STOP = "stop";
}
