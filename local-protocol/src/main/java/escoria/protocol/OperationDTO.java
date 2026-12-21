package escoria.protocol;

import java.util.List;

/**
 * Discovery metadata for a concrete {@code Operation} class (including compiled Routines).
 *
 * @param className   fully qualified Java class name
 * @param title       short human-friendly label for UI presentation
 * @param description human-readable explanation of what this Operation does
 * @param inputType   reflection-derived structure of the concrete input class
 * @param outputType  reflection-derived structure of the concrete output class
 * @param families    sorted fully qualified names of any {@code Family} interfaces implemented
 */
public record OperationDTO(
    String className,
    String title,
    String description,
    TypeDTO inputType,
    TypeDTO outputType,
    List<String> families
) {}
