package escoria.protocol;

import java.util.UUID;

import tools.jackson.databind.JsonNode;

/**
 * Arguments for the {@code "updateTrigger"} local-protocol endpoint.
 *
 * @param id             identifier of the existing Trigger to update
 * @param name           updated owner-facing Trigger name
 * @param operationClass updated fully qualified class name of the bound Operation
 * @param input          updated configured Operation input as JSON, or {@code null}
 * @param config         updated Trigger-specific configuration as JSON, or {@code null}
 * @param enabled        whether the updated Trigger should be active
 */
public record UpdateTriggerRequest(
    UUID id,
    String name,
    String operationClass,
    JsonNode input,
    JsonNode config,
    boolean enabled
) {
    public UpdateTriggerRequest {
        if (input != null && input.isNull()) input = null;
        if (config != null && config.isNull()) config = null;
    }
}
