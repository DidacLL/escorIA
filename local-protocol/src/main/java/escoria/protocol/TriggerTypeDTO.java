package escoria.protocol;

/**
 * Metadata for a discovered concrete {@code Trigger<C>} subclass so frontends can render
 * configuration controls dynamically without hardcoding trigger classes or config fields.
 */
public record TriggerTypeDTO(
    String className,
    String title,
    String description,
    TypeDTO configType
) {}
