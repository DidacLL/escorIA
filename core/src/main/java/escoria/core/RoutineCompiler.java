package escoria.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.VariableElement;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;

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
        return core.getFamilies().keySet().stream()
            .filter(family -> family.getName().equals(name))
            .findFirst()
            .orElseThrow(() ->
                new IllegalArgumentException("Unknown family: " + name)
            );
    }

    public String generate(
        String className,
        Class<?> family,
        String body,
        boolean resumable
    ) {
        var contract = core.getFamilies().get(family);

        if (contract == null) {
            throw new IllegalArgumentException(
                "Unknown family: " + family.getName()
            );
        }

        // Provisional: canonical names may not be valid Java source spellings.
        // Reflection Type remains a valid alternative; verify arrays and nested classes.
        return generate(
            className,
            contract.containedType(0).toCanonical(),
            contract.containedType(1).toCanonical(),
            family,
            body,
            resumable
        );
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
            className, inputType, outputType, family, false,
            executionMethod(inputType, outputType, body)
        );
    }

    private String executionMethod(String inputType, String outputType, String body) {
        return """
            @Override
            public %s execute(%s input, Consumer<%s> output) {
                %s
            }
            """.formatted(outputType, inputType, outputType, body);
    }

    private String generateClass(
        String className,
        String inputType,
        String outputType,
        Class<?> family,
        boolean resumable,
        String execution
    ) {
        int separator = className.lastIndexOf('.');
        String name = className.substring(separator + 1);

        String packageDeclaration = separator < 0
            ? ""
            : "package " + className.substring(0, separator) + ";";

        String interfaces = family == null
            ? ""
            : " implements " + family.getCanonicalName();

        String superclass = resumable ? "ResumableOperation" : "Operation";

        return """
            %s

            import escoria.core.Core;
            import escoria.core.Operation;
            import escoria.core.ResumableOperation;
            import java.util.function.Consumer;
            %s

            public class %s extends %s<%s, %s>%s {

                public %s(Core core) {
                    super(core);
                }

                %s
            }
            """.formatted(
                packageDeclaration,
                generateImports(className),
                name,
                superclass,
                inputType,
                outputType,
                interfaces,
                name,
                execution
            );
    }

    private String generateImports(String className) {
        int separator = className.lastIndexOf('.');

        String ownPackage = separator < 0
            ? ""
            : className.substring(0, separator);

        return Stream.concat(
                core.getOperations().keySet().stream(),
                core.getFamilies().keySet().stream()
            )
            .map(Class::getPackageName)
            .filter(name -> !name.isEmpty())
            .filter(name -> !name.equals(ownPackage))
            .distinct()
            .sorted()
            .map(name -> "import " + name + ".*;")
            .collect(Collectors.joining("\n"));
    }

    private record Variable(String name, String type, boolean declaredFinal) {}

    private record Segment(String body, List<Variable> retained) {}

    private List<Segment> analyzeBody(
        String className, String inputType, String outputType,
        Class<?> family, String body
    ) {
        // Attribute the original Java body in its real compilation context.
        // This marker exists only in the analysis source, never in the class file.
        String source = generateClass(
            className, inputType, outputType, family, false,
            executionMethod(inputType, outputType, body)
                + "\nprivate void checkpoint(Object... values) {}"
        );

        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();

        if (compiler == null) {
            throw new IllegalStateException("JDK compiler unavailable");
        }

        try (var manager = compiler.getStandardFileManager(
            diagnostics, null, StandardCharsets.UTF_8
        )) {
            var task = (JavacTask) compiler.getTask(
                null, manager, diagnostics,
                List.of("-classpath", classpath(), "-proc:none"), null,
                List.of(sourceUnit(className, source))
            );

            var unit = task.parse().iterator().next();
            requireValidSource(diagnostics);
            var declaration = (ClassTree) unit.getTypeDecls().getFirst();
            var method = declaration.getMembers().stream()
                .filter(MethodTree.class::isInstance)
                .map(MethodTree.class::cast)
                .filter(m -> m.getName().contentEquals("execute"))
                .findFirst().orElseThrow();

            task.analyze();
            requireValidSource(diagnostics);

            var trees = Trees.instance(task);
            var positions = trees.getSourcePositions();
            var segments = new ArrayList<Segment>();
            int start = (int) positions.getStartPosition(unit, method.getBody()) + 1;
            int end = (int) positions.getEndPosition(unit, method.getBody()) - 1;

            for (var statement : method.getBody().getStatements()) {
                if (!(statement instanceof ExpressionStatementTree expression
                    && expression.getExpression() instanceof MethodInvocationTree call
                    && call.getMethodSelect() instanceof IdentifierTree name
                    && name.getName().contentEquals("checkpoint"))) {
                    continue;
                }

                var retained = new ArrayList<Variable>();

                for (var argument : call.getArguments()) {
                    if (!(argument instanceof IdentifierTree)) {
                        throw new IllegalArgumentException(
                            "Checkpoint requires a variable: " + argument
                        );
                    }

                    var element = trees.getElement(TreePath.getPath(unit, argument));
                    if (!(element instanceof VariableElement variable)
                        || !(variable.getKind() == ElementKind.LOCAL_VARIABLE
                            || (variable.getKind() == ElementKind.PARAMETER
                                && variable.getSimpleName().contentEquals("input")))) {
                        throw new IllegalArgumentException(
                            "Checkpoint requires a local variable or input: " + argument
                        );
                    }

                    var retainedVariable = new Variable(
                        variable.getSimpleName().toString(),
                        variable.asType().toString(),
                        variable.getModifiers().contains(Modifier.FINAL)
                    );

                    if (retained.contains(retainedVariable)) {
                        throw new IllegalArgumentException(
                            "Duplicate checkpoint variable: " + argument
                        );
                    }
                    retained.add(retainedVariable);
                }

                segments.add(new Segment(source.substring(start,
                    (int) positions.getStartPosition(unit, statement)), retained));
                start = (int) positions.getEndPosition(unit, statement);
            }

            segments.add(new Segment(source.substring(start, end), List.of()));
            return segments;

        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private void requireValidSource(DiagnosticCollector<JavaFileObject> diagnostics) {
        if (diagnostics.getDiagnostics().stream()
            .anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR)) {
            throw new IllegalArgumentException(String.join("\n",
                diagnostics.getDiagnostics().stream().map(Object::toString).toList()));
        }
    }

    private String generateResumable(
        String className,
        String inputType,
        String outputType,
        Class<?> family,
        String body
    ) {
        var segments = analyzeBody(className, inputType, outputType, family, body);

        var members = new StringBuilder("""
            @Override
            public %s execute(%s input, Consumer<%s> output,
                int __escoriaPosition, Object[] __escoriaValues,
                java.util.function.BiConsumer<Integer, Object[]> __escoriaRecorder) {

                switch (__escoriaPosition) {
            """.formatted(outputType, inputType, outputType));

        for (int i = 0; i < segments.size(); i++) {
            var segment = segments.get(i);
            members.append("case ").append(i).append(": {\n");

            if (i > 0) {
                var retained = segments.get(i - 1).retained();

                for (int j = 0; j < retained.size(); j++) {
                    var variable = retained.get(j);
                    String target = variable.name().equals("input")
                        ? "input"
                        : (variable.declaredFinal() ? "final " : "")
                            + variable.type() + " " + variable.name();

                    members.append("%s = (%s) __escoriaValues[%d];\n".formatted(
                        target, variable.type(), j
                    ));
                }
            }

            members.append(segment.body()).append('\n');

            if (i < segments.size() - 1) {
                String variables = String.join(", ", segment.retained().stream()
                    .map(Variable::name).toList());

                members.append("__escoriaValues = new Object[]{%s};\n".formatted(variables));
                members.append("__escoriaRecorder.accept(%d, __escoriaValues);\n".formatted(i + 1));
            }

            members.append("}\n");
        }

        members.append("""
                default:
                    throw new IllegalStateException("Unknown checkpoint: " + __escoriaPosition);
                }
            }
            """);

        return generateClass(
            className, inputType, outputType, family, true,
            members.toString()
        );
    }

    private String classpath() {
        return System.getProperty("java.class.path");
    }

    private JavaFileObject sourceUnit(String className, String source) {
        return new SimpleJavaFileObject(
            URI.create("string:///" + className.replace('.', '/') + ".java"),
            JavaFileObject.Kind.SOURCE
        ) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
    }

    public synchronized CompilationResult compile(RoutineSource source)
        throws IOException {

        String generated;
        try {
            generated = generate(source);
        } catch (IllegalArgumentException failure) {
            return new CompilationResult(false, List.of(failure.toString()));
        }

        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();

        if (compiler == null) {
            throw new IllegalStateException("JDK compiler unavailable");
        }

        var unit = sourceUnit(source.className(), generated);

        Files.createDirectories(classes);

        try (var manager = compiler.getStandardFileManager(
            diagnostics, null, StandardCharsets.UTF_8
        )) {
            boolean successful = compiler.getTask(
                null,
                manager,
                diagnostics,
                List.of("-classpath", classpath(), "-d", classes.toString()),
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
