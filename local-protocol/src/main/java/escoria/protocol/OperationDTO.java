package escoria.protocol;

import java.util.List;

public record OperationDTO(
    String className,
    String inputType,
    String outputType,
    List<String> families
) {}
