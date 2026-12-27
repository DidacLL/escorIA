package escoria.protocol;

import java.util.UUID;

import tools.jackson.databind.JsonNode;

/**
 * Wire representation of a persisted, configurable Trigger bound to an Operation.
 *
 * @param id             unique Trigger identifier
 * @param triggerClass   fully qualified class name of the {@code Trigger} subclass
 * @param name           owner-facing Trigger name
 * @param operationClass fully qualified class name of the bound Operation
 * @param input          optional configured Operation input as JSON, or {@code null}
 * @param config         Trigger-specific configuration as JSON, or {@code null}
 * @param enabled        whether the Trigger is currently active
 */
public record TriggerDTO(
    UUID id,
    String triggerClass,
    String name,
    String operationClass,
    JsonNode input,
    JsonNode config,
    boolean enabled
) {
    public TriggerDTO {
        if (input != null && input.isNull()) input = null;
        if (config != null && config.isNull()) config = null;
    }
}
