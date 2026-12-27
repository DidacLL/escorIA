package escoria.core;

/**
 * Named event declared in Core for discovery and {@link EventTrigger} binding.
 *
 * @param name        unique event name
 * @param description human-readable explanation of when this event is emitted
 */
public record DeclaredEvent(
    String name,
    String description
) {}
