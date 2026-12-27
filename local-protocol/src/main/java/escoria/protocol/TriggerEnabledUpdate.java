package escoria.protocol;

import java.util.UUID;

/** Request payload to enable or disable an existing trigger without restarting Core. */
public record TriggerEnabledUpdate(
    UUID id,
    boolean enabled
) {}
