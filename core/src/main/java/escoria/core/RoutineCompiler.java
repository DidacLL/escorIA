package escoria.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.lang.model.element.ElementKind;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.VariableElement;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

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

/**
 * Generates and compiles owner-authored Java Routines into ordinary {@code .class} files.
 *
 * <p>The owner writes only the raw body of {@code execute} (plus form fields in
 * {@link RoutineSource}). This compiler wraps it in an {@link Operation} or
 * {@link ResumableOperation} subclass with imports for all discovered Operations and families,
 * compiles it in memory using the JDK compiler, and writes the resulting {@code .class} file to
 * the writable {@code classes/} directory so it is discovered on the next Core start.
 */
public class RoutineCompiler {

    private final Core core;
    private final Path classes;

    public RoutineCompiler(Core core, Path classes) {
        this.core = core;
        this.classes = classes;
    }

    /** Generates the complete Java source for {@code source} (using family types when a family is set). */
    public String generate(RoutineSource source) {
        if (source.family() != null && !source.family().isBlank()) {
            var info = core.getFamilies().get(source.family());
            if (info == null) {
                throw new IllegalArgumentException(
                    "Unknown family: " + source.family()
                );
            }

            return generate(
                source.className(),
                info.inputType().getCanonicalName(),
                info.outputType().getCanonicalName(),
                info.type(),
                source.body(),
                source.resumable()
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
            import escoria.core.Run;
            import java.util.function.Consumer;
            %s

            public class %s extends %s<%s, %s>%s {

                public %s(Core core) {
                    super(core);
                }

                private <A, B> Run run(Class<? extends Operation<A, B>> type, A input) {
                    return core.run(type, input);
                }

                private <A, B> Run run(Operation<A, B> operation, A input) {
                    return core.run(operation, input);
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

    /**
     * Imports discovered Operations, Families and their concrete I/O classes explicitly (never
     * wildcard {@code import pkg.*}), skipping any simple class name that appears in multiple
     * packages so duplicate names like {@code Input} or {@code Result} never cause ambiguity.
     */
    private String generateImports(String className) {
        int separator = className.lastIndexOf('.');

        String ownPackage = separator < 0
            ? ""
            : className.substring(0, separator);

        List<Class<?>> candidates = Stream.concat(
                core.getOperations().values().stream()
                    .flatMap(info -> Stream.of(info.type(), info.inputType(), info.outputType())),
                core.getFamilies().values().stream()
                    .flatMap(info -> Stream.of(info.type(), info.inputType(), info.outputType()))
            )
            .map(RoutineCompiler::unwrapArray)
            .filter(type -> !type.isPrimitive())
            .filter(type -> type.getCanonicalName() != null)
            .filter(type -> !type.getPackageName().isEmpty())
            .filter(type -> !type.getPackageName().equals("java.lang"))
            .filter(type -> !type.getPackageName().equals(ownPackage))
            .distinct()
            .toList();

        Map<String, Long> simpleNameCounts = candidates.stream()
            .collect(Collectors.groupingBy(Class::getSimpleName, Collectors.counting()));

        return candidates.stream()
            .filter(type -> simpleNameCounts.get(type.getSimpleName()) == 1)
            .map(Class::getCanonicalName)
            .sorted()
            .map(name -> "import " + name + ";")
            .collect(Collectors.joining("\n"));
    }

    private static Class<?> unwrapArray(Class<?> type) {
        while (type.isArray()) {
            type = type.getComponentType();
        }
        return type;
    }

    private record Variable(String name, String type, boolean declaredFinal) {}

    private record Segment(String body, List<Variable> retained) {}

    /**
     * Pass 1 for resumable Routines: parses and type-attributes the raw body in memory with
     * {@code javac}'s Trees API ({@code com.sun.source.*}) to split top-level {@code checkpoint(...)}
     * statements into segments and resolve each retained variable's concrete Java type (including
     * {@code var}-inferred locals).
     *
     * <p>By design, {@code checkpoint(...)} calls must be top-level statements in {@code execute}.
     * Nothing is written to disk during this pass.
     */
    // TODO: Verify generated switch cases and retained-variable types against representative Routines (see TECHDEBT.md).
    private List<Segment> analyzeBody(
        String className, String inputType, String outputType,
        Class<?> family, String body
    ) {
        // Temporary dummy checkpoint(...) method lets javac attribute the author's code unchanged.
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

    /**
     * Emits a fall-through {@code switch (__escoriaPosition)} inside {@link ResumableOperation}.
     * Normal execution runs straight through in memory (passing Java references in {@code Object[]}
     * to the async recorder); recovery enters directly at the saved case with restored values.
     */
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

    /** Reuses Core's own classpath (shipped JARs + compiled Routine classes directory). */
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

    /**
     * Generates and compiles {@code source} to {@code classes/}, serialized relative to other
     * compile requests. Newly compiled Routines are picked up on the next Core startup.
     */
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

            return new CompilationResult(
                successful,
                diagnostics.getDiagnostics().stream()
                    .map(Object::toString)
                    .toList()
            );
        }
    }
}
