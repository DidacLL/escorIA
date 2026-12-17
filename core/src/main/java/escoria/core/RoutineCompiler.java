package escoria.core;

import java.lang.reflect.Type;
import java.nio.file.Path;
import javax.tools.DiagnosticListener;
import javax.tools.JavaFileObject;

public class RoutineCompiler {

    public static String generate(
        String className,
        Class<?> family,
        String body,
        boolean resumable
    );

    public static String generate(
        String className,
        Type inputType,
        Type outputType,
        String body,
        boolean resumable
    ) {
        // Generate Operation subclass and constructor.

        // For ordinary Routines, insert body into execute.

        // For resumable Routines:
        // Identify checkpoint(...) calls.
        // Assign continuation positions automatically.
        // Replace calls with core.saveCheckpoint(...).
        // Generate continuation constructor.
        // Transform execution into a fall-through switch.
        // Restore explicitly retained values at each entry point.
    }

    public static boolean compile(
        Path source,
        DiagnosticListener<? super JavaFileObject> diagnostics
    );
}
