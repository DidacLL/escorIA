package escoria.core;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

import escoria.protocol.CompilationResult;
import escoria.protocol.RoutineSource;

public class RoutineCompiler {

    private final Core core;
    private final Path classes;

    public RoutineCompiler(Core core, Path classes) {
        this.core = core;
        this.classes = classes;
    }

    public String generate(RoutineSource source) {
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
            import com.fasterxml.jackson.annotation.JacksonInject;
            import com.fasterxml.jackson.annotation.JsonCreator;
            import com.fasterxml.jackson.annotation.JsonProperty;
            import com.fasterxml.jackson.annotation.OptBoolean;
            %s

            public class %s extends Operation<%s, %s>%s {

                @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
                public %s(@JacksonInject(value = "core", useInput = OptBoolean.FALSE) Core residentCore) {
                    super(residentCore);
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
        // Resolve their actual types, including var and generic arguments.
        // Preserve the declarations and scope when reintroducing locals
        // (the input parameter is assigned rather than redeclared).
        // Diagnose invalid checkpoints in the original Java source.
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

        var members = new StringBuilder("""
            @JsonProperty
            private int checkpointPosition;
            """);

        var execution = new StringBuilder("""
            try {
                switch (this.checkpointPosition) {
            """);

        var reset = new StringBuilder("this.checkpointPosition = 0;\n");

        for (int i = 0; i < segments.size(); i++) {
            var segment = segments.get(i);

            execution.append("case ").append(i).append(": {\n");

            if (i > 0) {
                var retained = segments.get(i - 1).retained();

                for (int j = 0; j < retained.size(); j++) {
                    var variable = retained.get(j);
                    String field = "checkpoint" + i + "_" + j + "_" + variable.name();

                    String target = variable.name().equals("input")
                        ? "input" : variable.type() + " " + variable.name();

                    execution.append("%s = this.%s;\n".formatted(target, field));
                    // The local now holds the value; no obsolete retained
                    // reference is carried into subsequent checkpoints.
                    execution.append("this.%s = %s;\n".formatted(
                        field, defaultValue(variable.type())
                    ));
                }
            }

            execution.append(segment.body()).append('\n');

            if (i < segments.size() - 1) {
                var retained = segment.retained();
                int position = i + 1;

                for (int j = 0; j < retained.size(); j++) {
                    var variable = retained.get(j);
                    String field = "checkpoint" + position + "_" + j + "_" + variable.name();

                    members.append("@JsonProperty\nprivate %s %s;\n".formatted(
                        variable.type(), field
                    ));
                    execution.append("this.%s = %s;\n".formatted(
                        field, variable.name()
                    ));
                    reset.append("this.%s = %s;\n".formatted(
                        field, defaultValue(variable.type())
                    ));
                }

                execution.append("this.checkpointPosition = %d;\n".formatted(position));
                execution.append("this.core.saveCheckpoint();\n");
            }

            execution.append("}\n");
        }

        execution.append("""
                default:
                    throw new IllegalStateException("Unknown checkpoint: " + this.checkpointPosition);
                }
            } finally {
            """);
        execution.append(reset).append("}\n");

        return generateClass(
            className, inputType, outputType, family,
            members.toString(), execution.toString()
        );
    }

    private static String defaultValue(String type) {
        return switch (type) {
            case "boolean" -> "false";
            case "byte", "short", "char", "int", "long", "float", "double" -> "0";
            default -> "null";
        };
    }

    public synchronized CompilationResult compile(RoutineSource source)
        throws IOException {

        String generated = generate(source);
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();

        if (compiler == null) {
            throw new IllegalStateException("JDK compiler unavailable");
        }

        var unit = new SimpleJavaFileObject(
            URI.create("string:///" +
                source.className().replace('.', '/') + ".java"),
            JavaFileObject.Kind.SOURCE
        ) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return generated;
            }
        };

        Files.createDirectories(classes);

        String classpath = System.getProperty("java.class.path")
            + File.pathSeparator + classes.toAbsolutePath();

        try (var manager = compiler.getStandardFileManager(
            diagnostics, null, StandardCharsets.UTF_8
        )) {
            boolean successful = compiler.getTask(
                null,
                manager,
                diagnostics,
                List.of("-classpath", classpath, "-d", classes.toString()),
                null,
                List.of(unit)
            ).call();

            // Diagnostics currently refer to the generated Java class.
            // Map these positions to the original body during generator development.
            return new CompilationResult(
                successful,
                diagnostics.getDiagnostics().stream()
                    .map(Object::toString)
                    .toList()
            );
        }
    }
}
