package escoria.protocol;

import tools.jackson.databind.JsonNode;

/**
 * Arguments for the {@code "emitEvent"} local-protocol endpoint.
 *
 * @param eventName name of the event being emitted
 * @param payload   optional event payload as JSON, or {@code null}
 */
public record EventEmissionDTO(
    String eventName,
    JsonNode payload
) {
    public EventEmissionDTO {
        if (payload != null && payload.isNull()) payload = null;
    }
}
