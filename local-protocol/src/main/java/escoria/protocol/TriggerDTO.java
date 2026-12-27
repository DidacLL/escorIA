package escoria.protocol;

import java.util.UUID;

import tools.jackson.databind.JsonNode;

/**
 * Persisted trigger binding an event or OS condition to an Operation or Routine class.
 *
 * @param id unique trigger identity (null when creating a new trigger; assigned by Core)
 * @param name human-readable owner label
 * @param triggerClass fully qualified {@code escoria.core.Trigger} subclass name
 * @param config trigger-specific JSON configuration (e.g. event name, directory, shortcut, interval)
 * @param operationClass fully qualified target Operation or Routine class name
 * @param input optional configured JSON input matching the Operation's input type (nullable)
 * @param enabled whether the trigger is currently active
 */
public record TriggerDTO(
    UUID id,
    String name,
    String triggerClass,
    JsonNode config,
    String operationClass,
    JsonNode input,
    boolean enabled
) {}
