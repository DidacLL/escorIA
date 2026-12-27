package escoria.protocol;

import tools.jackson.databind.JsonNode;

/**
 * Arguments for the {@code "createTrigger"} local-protocol endpoint.
 *
 * @param triggerClass   fully qualified class name of the discovered {@code Trigger} subclass
 * @param name           owner-facing Trigger name
 * @param operationClass fully qualified class name of the bound Operation
 * @param input          optional configured Operation input as JSON, or {@code null}
 * @param config         Trigger-specific configuration as JSON, or {@code null}
 * @param enabled        whether to activate the Trigger immediately after creation
 */
public record CreateTriggerRequest(
    String triggerClass,
    String name,
    String operationClass,
    JsonNode input,
    JsonNode config,
    boolean enabled
) {
    public CreateTriggerRequest {
        if (input != null && input.isNull()) input = null;
        if (config != null && config.isNull()) config = null;
    }
}
