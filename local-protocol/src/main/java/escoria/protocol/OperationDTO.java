package escoria.protocol;

import java.util.List;

/**
 * Discovery metadata for a concrete {@code Operation} class (including compiled Routines).
 *
 * @param className  fully qualified Java class name
 * @param inputType  reflection-derived structure of the concrete input class
 * @param outputType reflection-derived structure of the concrete output class
 * @param families   sorted fully qualified names of any {@code Family} interfaces implemented
 */
public record OperationDTO(
    String className,
    TypeDTO inputType,
    TypeDTO outputType,
    List<String> families
) {}
