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
 * @param category    optional user-facing category declared by the Operation
 * @param advanced    true when this Operation is a low-level/internal building block collapsed by default
 * @param routine     true when the actual class is a Routine subclass
 */
public record OperationDTO(
    String className,
    String title,
    String description,
    TypeDTO inputType,
    TypeDTO outputType,
    List<String> families,
    String category,
    boolean advanced,
    boolean routine
) {
    public OperationDTO {
        category = category == null ? "" : category;
    }

    public OperationDTO(
        String className,
        String title,
        String description,
        TypeDTO inputType,
        TypeDTO outputType,
        List<String> families
    ) {
        this(className, title, description, inputType, outputType, families, "", false, false);
    }

    public OperationDTO(
        String className,
        String title,
        String description,
        TypeDTO inputType,
        TypeDTO outputType,
        List<String> families,
        String category,
        boolean advanced
    ) {
        this(className, title, description, inputType, outputType, families, category, advanced, false);
    }
}
