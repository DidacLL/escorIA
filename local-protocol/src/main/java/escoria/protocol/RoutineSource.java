package escoria.protocol;

public record RoutineSource(
    String className,
    String family,
    String inputType,
    String outputType,
    boolean resumable,
    String body
) {}
