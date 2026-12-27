package escoria.protocol;

/** Named event declared by Core, Companion, Dashboard, or another caller for {@code EventTrigger}s. */
public record DeclaredEvent(
    String name,
    String description
) {}
