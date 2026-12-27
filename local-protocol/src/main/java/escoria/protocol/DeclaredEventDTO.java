package escoria.protocol;

/**
 * Named event declared for discovery and {@code EventTrigger} binding.
 *
 * @param name        unique event name
 * @param description human-readable explanation of when this event is emitted
 */
public record DeclaredEventDTO(
    String name,
    String description
) {}
