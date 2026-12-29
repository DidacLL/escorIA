package escoria.protocol;

/**
 * Discovery metadata for a concrete {@code Trigger} subclass.
 *
 * @param className   fully qualified Java class name
 * @param title       short human-friendly label for UI presentation
 * @param description human-readable explanation of what this Trigger reacts to
 * @param configType  reflection-derived structure of the concrete Trigger configuration class
 */
public record TriggerTypeDTO(
    String className,
    String title,
    String description,
    TypeDTO configType
) {}
