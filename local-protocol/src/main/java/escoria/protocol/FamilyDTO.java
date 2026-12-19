package escoria.protocol;

/**
 * Discovery metadata for an Operation family interface ({@code Family<I, O>}).
 *
 * @param className  fully qualified Java interface name
 * @param inputType  canonical Java source name of the family's concrete input class
 * @param outputType canonical Java source name of the family's concrete output class
 */
public record FamilyDTO(
    String className,
    String inputType,
    String outputType
) {}
