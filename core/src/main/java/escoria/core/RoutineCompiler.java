package escoria.core;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.tools.DiagnosticListener;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;

public class RoutineCompiler {

    private final Core core;
    private final Path classes;

    public RoutineCompiler(Core core, Path classes) {
        this.core = core;
        this.classes = classes;
    }

    public String generate(
        String className,
        Class<?> family,
        String body,
        boolean resumable
    ) {
        // Obtain input and output types from the family contract.
        // Generate the class implementing the family.
    }

    public String generate(
        String className,
        Type inputType,
        Type outputType,
        String body,
        boolean resumable
    ) {
        return generate(
            className, inputType, outputType,
            null, body, resumable
        );
    }

    private String generate(
        String className,
        Type inputType,
        Type outputType,
        Class<?> family,
        String body,
        boolean resumable
    ) {
        if (resumable) {
            return generateResumable(
                className, inputType, outputType,
                family, body
            );
        }

        int separator = className.lastIndexOf('.');
        String name = className.substring(separator + 1);

        String packageDeclaration = separator < 0
            ? ""
            : "package " + className.substring(0, separator) + ";";

        String interfaces = family == null
            ? ""
            : " implements " + family.getCanonicalName();

        return """
            %s

            import escoria.core.Core;
            import escoria.core.Operation;
            import java.util.function.Consumer;
            %s

            public class %s extends Operation<%s, %s>%s {

                public %s(Core core) {
                    super(core);
                }

                @Override
                public %s execute(%s input, Consumer<%s> output) {
                    %s
                }
            }
            """.formatted(
                packageDeclaration,
                generateImports(className),
                name,
                inputType.getTypeName(),
                outputType.getTypeName(),
                interfaces,
                name,
                outputType.getTypeName(),
                inputType.getTypeName(),
                outputType.getTypeName(),
                body
            );
    }

    private String generateImports(String className) {
        // Import available Operation classes and their families
        // using core.getOperations().
        // Leave ambiguous simple names accessible by qualification.
    }

    private String generateResumable(
        String className,
        Type inputType,
        Type outputType,
        Class<?> family,
        String body
    ) {
        // Generate the same ordinary Operation structure,
        // with checkpoint statements, continuation constructor
        // and execution entry dispatch.
    }

    public boolean compile(
        Path source,
        DiagnosticListener<? super JavaFileObject> diagnostics
    ) throws IOException {

        var compiler = ToolProvider.getSystemJavaCompiler();

        Files.createDirectories(classes);

        String classpath =
            System.getProperty("java.class.path")
            + File.pathSeparator
            + classes.toAbsolutePath();

        try (var manager = compiler.getStandardFileManager(
            diagnostics, null, StandardCharsets.UTF_8
        )) {
            return compiler.getTask(
                null,
                manager,
                diagnostics,
                List.of(
                    "-classpath", classpath,
                    "-d", classes.toString()
                ),
                null,
                manager.getJavaFileObjects(source)
            ).call();
        }
    }
}
