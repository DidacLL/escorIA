package escoria.protocol;

import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Request payload for activating a specific persisted Trigger by ID with optional event data. */
public record FireTriggerRequest(UUID id, JsonNode payload) {}
