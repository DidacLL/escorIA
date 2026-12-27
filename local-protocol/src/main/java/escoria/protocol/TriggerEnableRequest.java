package escoria.protocol;

import java.util.UUID;

/**
 * Arguments for the {@code "setTriggerEnabled"} local-protocol endpoint.
 *
 * @param id      identifier of the Trigger to enable or disable
 * @param enabled {@code true} to activate, {@code false} to deactivate
 */
public record TriggerEnableRequest(
    UUID id,
    boolean enabled
) {}
