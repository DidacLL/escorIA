package escoria.core;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import javax.tools.DiagnosticListener;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;

public class RoutineCompiler {

    public record Source(
        String className,
        String family,
        String inputType,
        String outputType,
        boolean resumable,
        String body
    ) {}

    private final Core core;
    private final Path classes;

    public RoutineCompiler(Core core, Path classes) {
        this.core = core;
        this.classes = classes;
    }

    public String generate(Source source) {
        if (source.family() != null && !source.family().isBlank()) {
            return generate(
                source.className(), resolveFamily(source.family()),
                source.body(), source.resumable()
            );
        }

        return generate(
            source.className(),
            source.inputType(),
            source.outputType(),
            null,
            source.body(),
            source.resumable()
        );
    }

    private Class<?> resolveFamily(String name) {
        // Resolve a selected family among discovered family interfaces.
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
            className, inputType.getTypeName(), outputType.getTypeName(),
            null, body, resumable
        );
    }

    private String generate(
        String className,
        String inputType,
        String outputType,
        Class<?> family,
        String body,
        boolean resumable
    ) {
        if (resumable) {
            return generateResumable(
                className, inputType, outputType, family, body
            );
        }

        return generateClass(
            className, inputType, outputType, family, "", body
        );
    }

    private String generateClass(
        String className,
        String inputType,
        String outputType,
        Class<?> family,
        String members,
        String body
    ) {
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

                %s

                @Override
                public %s execute(%s input, Consumer<%s> output) {
                    %s
                }
            }
            """.formatted(
                packageDeclaration,
                generateImports(className),
                name,
                inputType,
                outputType,
                interfaces,
                name,
                members,
                outputType,
                inputType,
                outputType,
                body
            );
    }

    private String generateImports(String className) {
        // Import available Operation classes and their families
        // using core.getOperations().
        // Leave ambiguous simple names accessible by qualification.
    }

    // Temporary compiler data, not generated checkpoint classes.
    private record Variable(String name, String type) {}

    private record Segment(String body, List<Variable> retained) {}

    private List<Segment> analyzeBody(
        String className,
        String inputType,
        String outputType,
        Class<?> family,
        String body
    ) {
        // Use the JDK compiler's syntax trees and type analysis in the
        // generated class context, including its imports and signature.
        // Identify top-level checkpoint calls and resolve their variables.
        // Preserve the original statements between checkpoints.
        // Each segment ends at a checkpoint except the last segment.
        // Retained variables follow their original argument order.
        // Diagnose invalid checkpoints and choose non-conflicting
        // generated identifiers before emitting the execution body.
    }

    private String generateResumable(
        String className,
        String inputType,
        String outputType,
        Class<?> family,
        String body
    ) {
        var segments = analyzeBody(
            className, inputType, outputType, family, body
        );

        String name = className.substring(className.lastIndexOf('.') + 1);

        var members = new StringBuilder("""
            private int position;
            private Object[] retainedValues;

            public %s(Core core, int position, Object[] retainedValues) {
                this(core);
                this.position = position;
                this.retainedValues = retainedValues;
            }

            public static java.lang.reflect.Type[] checkpointTypes(int position) {
                return switch (position) {
            """.formatted(name));

        var execution = new StringBuilder("""
            int entry = position;
            Object[] values = retainedValues;
            position = 0;
            retainedValues = null;

            switch (entry) {
            """);

        for (int i = 0; i < segments.size(); i++) {
            var segment = segments.get(i);

            execution.append("case ").append(i).append(": {\n");

            if (i > 0) {
                var retained = segments.get(i - 1).retained();

                for (int j = 0; j < retained.size(); j++) {
                    var variable = retained.get(j);

                    execution.append("%s %s = (%s) values[%d];\n".formatted(
                        variable.type(), variable.name(), variable.type(), j
                    ));
                }
            }

            execution.append(segment.body()).append('\n');

            if (i < segments.size() - 1) {
                String variables = segment.retained().stream()
                    .map(Variable::name)
                    .collect(Collectors.joining(", "));

                String types = segment.retained().stream()
                    .map(Variable::type)
                    .map(RoutineCompiler::typeExpression)
                    .collect(Collectors.joining(", "));

                execution.append("values = new Object[]{%s};\n".formatted(variables));
                execution.append("core.saveCheckpoint(%d, values);\n".formatted(i + 1));
                members.append("case %d -> new java.lang.reflect.Type[]{%s};\n"
                    .formatted(i + 1, types));
            }

            execution.append("}\n");
        }

        execution.append("""
            default:
                throw new IllegalStateException("Unknown checkpoint: " + entry);
            }
            """);

        members.append("""
                default -> throw new IllegalArgumentException(
                    "Unknown checkpoint: " + position
                );
                };
            }
            """);

        return generateClass(
            className, inputType, outputType, family,
            members.toString(), execution.toString()
        );
    }

    private static String typeExpression(String type) {
        if (!type.contains("<")) {
            return type + ".class";
        }

        // Preserve the generic arguments of parameterized types.
        return "new tools.jackson.core.type.TypeReference<" + type
            + ">() {}.getType()";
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
