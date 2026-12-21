package escoria.protocol;

import java.util.List;

/**
 * Result of compiling a Routine in the Core.
 *
 * @param successful  whether {@code javac} produced a class file without errors
 * @param diagnostics compiler messages (errors and warnings) to display in the editor
 */
public record CompilationResult(
    boolean successful,
    List<String> diagnostics
) {}
