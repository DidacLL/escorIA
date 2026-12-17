package escoria.core;

import java.lang.reflect.Type;
import java.nio.file.Path;
import javax.tools.DiagnosticListener;
import javax.tools.JavaFileObject;

public class RoutineCompiler {

    public static String generate(
        String className,
        Class<?> family,
        String body
    );

    public static String generate(
        String className,
        Type inputType,
        Type outputType,
        String body
    );

    public static boolean compile(
        Path source,
        DiagnosticListener<? super JavaFileObject> diagnostics
    );
}
