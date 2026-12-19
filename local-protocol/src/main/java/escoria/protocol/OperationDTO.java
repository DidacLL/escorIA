package escoria.protocol;

import java.util.List;

/**
 * Discovery metadata for a concrete {@code Operation} class (including compiled Routines).
 *
 * @param className  fully qualified Java class name
 * @param inputType  canonical Java source name of the concrete input class
 * @param outputType canonical Java source name of the concrete output class
 * @param families   sorted fully qualified names of any {@code Family} interfaces implemented
 */
public record OperationDTO(
    String className,
    String inputType,
    String outputType,
    List<String> families
) {}
