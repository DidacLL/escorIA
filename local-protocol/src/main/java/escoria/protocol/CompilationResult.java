package escoria.protocol;

import java.util.List;

public record CompilationResult(
    boolean successful,
    List<String> diagnostics
) {}
