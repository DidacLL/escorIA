package escoria.core;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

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
 * {@link RoutineSource}). This compiler wraps it in a {@link Routine} or
 * {@link ResumableRoutine} subclass with the explicit {@code imports} chosen by the author,
 * compiles it in memory using the JDK compiler, and writes the resulting {@code .class} file to
 * the writable {@code classes/} directory so it is discovered on the next Core start.
 */
public class RoutineCompiler {

    private final Core core;
    private final Path classes;
    private final RoutineClassFiles classFiles;

    public RoutineCompiler(Core core, Path classes) {
        this.core = core;
        this.classes = classes;
        this.classFiles = new RoutineClassFiles(classes);
    }

    /** Generates the complete Java source for {@code source} (using family types when a family is set). */
    public String generate(RoutineSource source) {
        var inputFields = parseInputFields(source.inputFields());
        if (source.family() != null && !source.family().isBlank()) {
            if (!inputFields.isEmpty()) {
                throw new IllegalArgumentException(
                    "Cannot declare custom inputFields when a Family is selected."
                );
            }
            var info = core.getFamilies().get(source.family());
            if (info == null) {
                throw new IllegalArgumentException(
                    "Unknown family: " + source.family()
                );
            }

            return generate(
                source.className(),
                source.title(),
                source.description(),
                info.inputType().getCanonicalName(),
                info.outputType().getCanonicalName(),
                info.type(),
                source.imports(),
                source.sharedOperations(),
                List.of(),
                source.body(),
                source.resumable()
            );
        }

        String resolvedInput = inputFields.isEmpty()
            ? source.inputType()
            : simpleClassName(source.className()) + ".Input";

        return generate(
            source.className(),
            source.title(),
            source.description(),
            resolvedInput,
            source.outputType(),
            null,
            source.imports(),
            source.sharedOperations(),
            inputFields,
            source.body(),
            source.resumable()
        );
    }

    private String generate(
        String className,
        String title,
        String description,
        String inputType,
        String outputType,
        Class<?> family,
        List<String> imports,
        List<String> sharedOperations,
        List<InputField> inputFields,
        String body,
        boolean resumable
    ) {
        if (resumable) {
            return generateResumable(
                className, title, description, inputType, outputType, family,
                imports, sharedOperations, inputFields, body
            );
        }

        return generateClass(
            className, title, description, inputType, outputType, family,
            imports, sharedOperations, inputFields, false,
            executionMethod(inputType, outputType, body)
        );
    }

    private static String simpleClassName(String className) {
        if (className == null || className.isBlank()) {
            throw new IllegalArgumentException("Routine class name is required.");
        }
        int separator = className.lastIndexOf('.');
        return className.substring(separator + 1);
    }

    private record InputField(String type, String name) {}

    /**
     * Parses optional {@code "<Type> <name>"} compound input record field declarations.
     * Splits on the last whitespace so parameterized types with spaces (e.g. {@code Map<String, Integer> scores})
     * are preserved cleanly.
     */
    static List<InputField> parseInputFields(List<String> entries) {
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        var parsed = new ArrayList<InputField>();
        var seenNames = new java.util.HashSet<String>();
        for (String raw : entries) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String trimmed = raw.strip();
            int split = trimmed.lastIndexOf(' ');
            int tabSplit = trimmed.lastIndexOf('\t');
            split = Math.max(split, tabSplit);
            if (split <= 0 || split == trimmed.length() - 1) {
                throw new IllegalArgumentException(
                    "Compound input field must be '<Type> <name>': " + raw
                );
            }
            String type = trimmed.substring(0, split).strip().replace('$', '.');
            String name = trimmed.substring(split + 1).strip();
            if (!type.matches("[A-Za-z_][A-Za-z0-9_.<>?,\\s\\[\\]]*") || type.contains(";")) {
                throw new IllegalArgumentException("Invalid compound input field type: " + type);
            }
            if (!javax.lang.model.SourceVersion.isIdentifier(name)
                    || javax.lang.model.SourceVersion.isKeyword(name)) {
                throw new IllegalArgumentException("Invalid compound input field name: " + name);
            }
            if (!seenNames.add(name)) {
                throw new IllegalArgumentException("Duplicate compound input field name: " + name);
            }
            parsed.add(new InputField(type, name));
        }
        return List.copyOf(parsed);
    }

    private static String generateInputRecord(List<InputField> inputFields) {
        if (inputFields == null || inputFields.isEmpty()) {
            return "";
        }
        String components = inputFields.stream()
            .map(f -> f.type() + " " + f.name())
            .collect(Collectors.joining(", "));
        return "    public record Input(" + components + ") {}\n\n";
    }

    private String executionMethod(String inputType, String outputType, String body) {
        return """
            @Override
            protected %s execute(%s input, Consumer<%s> output) {
                %s
            }
            """.formatted(outputType, inputType, outputType, body);
    }

    private record SharedOperation(String type, String name) {}

    /**
     * Parses optional {@code "<Type> <name>"} declarations for shared Operation fields so generated
     * Routines follow the same {@code (Core)} + {@code (Core, SharedOp...)} + {@code AutoCloseable}
     * convention as handwritten Routines.
     */
    private static List<SharedOperation> parseSharedOperations(List<String> entries) {
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        var parsed = new ArrayList<SharedOperation>();
        var seenNames = new java.util.HashSet<String>();
        for (String raw : entries) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String[] parts = raw.strip().split("\\s+");
            if (parts.length != 2) {
                throw new IllegalArgumentException(
                    "Shared Operation must be '<Type> <name>': " + raw
                );
            }
            String type = parts[0].replace('$', '.');
            String name = parts[1];
            if (!type.matches("[A-Za-z_][A-Za-z0-9_.]*")) {
                throw new IllegalArgumentException("Invalid shared Operation type: " + type);
            }
            if (!javax.lang.model.SourceVersion.isIdentifier(name)
                    || javax.lang.model.SourceVersion.isKeyword(name)
                    || name.equals("core")
                    || name.equals("input")
                    || name.equals("output")
                    || name.equals("createdInternally")
                    || name.startsWith("__escoria")) {
                throw new IllegalArgumentException("Invalid shared Operation field name: " + name);
            }
            if (!seenNames.add(name)) {
                throw new IllegalArgumentException("Duplicate shared Operation field name: " + name);
            }
            parsed.add(new SharedOperation(type, name));
        }
        return List.copyOf(parsed);
    }

    private static String describeAnnotation(String title, String description) {
        String cleanTitle = title == null ? "" : title.strip();
        String cleanDesc = description == null ? "" : description.strip();
        if (cleanTitle.isEmpty() && cleanDesc.isEmpty()) {
            return "";
        }
        return "@escoria.core.Describe(title = \"" + escapeJava(cleanTitle)
            + "\", value = \"" + escapeJava(cleanDesc) + "\")\n";
    }

    private static String escapeJava(String value) {
        return value.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\r", "\\r")
            .replace("\n", "\\n");
    }

    private String generateClass(
        String className,
        String title,
        String description,
        String inputType,
        String outputType,
        Class<?> family,
        List<String> imports,
        List<String> sharedOperations,
        List<InputField> inputFields,
        boolean resumable,
        String execution
    ) {
        int separator = className.lastIndexOf('.');
        String name = className.substring(separator + 1);

        String packageDeclaration = separator < 0
            ? ""
            : "package " + className.substring(0, separator) + ";";

        var shared = parseSharedOperations(sharedOperations);
        var ifaceList = new ArrayList<String>();
        if (family != null) {
            ifaceList.add(family.getCanonicalName());
        }
        if (!shared.isEmpty()) {
            ifaceList.add("AutoCloseable");
        }
        String interfaces = ifaceList.isEmpty()
            ? ""
            : " implements " + String.join(", ", ifaceList);

        String superclass = resumable ? "ResumableRoutine" : "Routine";
        String inputRecord = generateInputRecord(inputFields);
        String constructorsAndFields = generateConstructorsAndFields(name, shared);

        return """
            %s

            import escoria.core.Core;
            import escoria.core.%s;
            import escoria.core.Run;
            import java.util.function.Consumer;
            %s

            %spublic class %s extends %s<%s, %s>%s {

            %s%s
                %s
            }
            """.formatted(
                packageDeclaration,
                superclass,
                generateImports(imports),
                describeAnnotation(title, description),
                name,
                superclass,
                inputType,
                outputType,
                interfaces,
                inputRecord,
                constructorsAndFields,
                execution
            );
    }

    private static String generateConstructorsAndFields(String name, List<SharedOperation> shared) {
        if (shared.isEmpty()) {
            return """
                    public %s(Core core) {
                        super(core);
                    }
                """.formatted(name);
        }

        var builder = new StringBuilder();
        for (var param : shared) {
            builder.append("    private final ").append(param.type())
                .append(' ').append(param.name()).append(";\n");
        }
        builder.append("    private final boolean createdInternally;\n\n");

        // Default (Core) constructor required for discovery, core.run(Class, input) and recovery.
        // If any later constituent constructor fails, close already-constructed AutoCloseables.
        builder.append("    public ").append(name).append("(Core core) {\n");
        builder.append("        super(core);\n");
        if (shared.size() == 1) {
            var param = shared.getFirst();
            builder.append("        this.").append(param.name())
                .append(" = new ").append(param.type()).append("(core);\n");
        } else {
            for (var param : shared) {
                builder.append("        ").append(param.type()).append(" __init_")
                    .append(param.name()).append(" = null;\n");
            }
            builder.append("        try {\n");
            for (var param : shared) {
                builder.append("            __init_").append(param.name())
                    .append(" = new ").append(param.type()).append("(core);\n");
            }
            builder.append("        } catch (Throwable failure) {\n");
            for (int i = shared.size() - 1; i >= 0; i--) {
                var param = shared.get(i);
                builder.append("            if (__init_").append(param.name()).append(" instanceof AutoCloseable c) {\n");
                builder.append("                try { c.close(); } catch (Exception suppressed) { failure.addSuppressed(suppressed); }\n");
                builder.append("            }\n");
            }
            builder.append("            throw failure;\n");
            builder.append("        }\n");
            for (var param : shared) {
                builder.append("        this.").append(param.name())
                    .append(" = __init_").append(param.name()).append(";\n");
            }
        }
        builder.append("        this.createdInternally = true;\n");
        builder.append("    }\n\n");

        // Shared-instance constructor for outer Routines reusing warm Operations across sub-Routines.
        String paramList = shared.stream()
            .map(p -> p.type() + " " + p.name())
            .collect(Collectors.joining(", "));
        builder.append("    public ").append(name).append("(Core core, ").append(paramList).append(") {\n");
        builder.append("        super(core);\n");
        for (var param : shared) {
            builder.append("        this.").append(param.name())
                .append(" = java.util.Objects.requireNonNull(").append(param.name())
                .append(", \"").append(param.name()).append("\");\n");
        }
        builder.append("        this.createdInternally = false;\n");
        builder.append("    }\n\n");

        // Close only internally created AutoCloseable fields; caller-owned shared instances stay alive.
        builder.append("    @Override\n");
        builder.append("    public void close() {\n");
        builder.append("        if (!createdInternally) {\n");
        builder.append("            return;\n");
        builder.append("        }\n");
        builder.append("        RuntimeException failure = null;\n");
        for (int i = shared.size() - 1; i >= 0; i--) {
            var param = shared.get(i);
            builder.append("        if (this.").append(param.name()).append(" instanceof AutoCloseable c) {\n");
            builder.append("            try {\n");
            builder.append("                c.close();\n");
            builder.append("            } catch (Exception ex) {\n");
            builder.append("                RuntimeException wrapped = ex instanceof RuntimeException r ? r : new RuntimeException(ex);\n");
            builder.append("                if (failure == null) {\n");
            builder.append("                    failure = wrapped;\n");
            builder.append("                } else {\n");
            builder.append("                    failure.addSuppressed(wrapped);\n");
            builder.append("                }\n");
            builder.append("            }\n");
            builder.append("        }\n");
        }
        builder.append("        if (failure != null) {\n");
        builder.append("            throw failure;\n");
        builder.append("        }\n");
        builder.append("    }\n");
        return builder.toString();
    }

    /** Emits only the explicit imports chosen by the Routine author. */
    private String generateImports(List<String> imports) {
        if (imports == null || imports.isEmpty()) {
            return "";
        }

        return imports.stream()
            .map(RoutineCompiler::normalizeImport)
            .filter(name -> !name.isEmpty())
            .distinct()
            .sorted()
            .map(name -> "import " + name + ";")
            .collect(Collectors.joining("\n"));
    }

    private static String normalizeImport(String entry) {
        if (entry == null) {
            return "";
        }
        String normalized = entry.strip();
        if (normalized.startsWith("import ")) {
            normalized = normalized.substring("import ".length()).strip();
        }
        if (normalized.endsWith(";")) {
            normalized = normalized.substring(0, normalized.length() - 1).strip();
        }
        return normalized.replace('$', '.');
    }

    private record Variable(String name, String type, boolean declaredFinal) {}

    private record Segment(String body, List<Variable> retained, int bodyOffset) {}

    /** A span copied from the author's body into the generated Java source. */
    private record BodySpan(int generatedStart, int generatedEnd, int bodyStart) {}

    private record GeneratedRoutine(String source, List<BodySpan> spans) {}

    private static final class AnalysisFailure extends RuntimeException {
        private final List<String> diagnostics;

        private AnalysisFailure(List<String> diagnostics) {
            super(String.join("\n", diagnostics));
            this.diagnostics = diagnostics;
        }
    }

    private static String diagnosticText(
        Diagnostic<? extends JavaFileObject> diagnostic,
        GeneratedRoutine generated,
        String body
    ) {
        String original = diagnostic.toString();
        long offset = diagnostic.getPosition();
        if (offset < 0) {
            return original;
        }
        for (var span : generated.spans()) {
            if (offset < span.generatedStart() || offset > span.generatedEnd()) {
                continue;
            }
            int position = Math.max(0, Math.min(body.length(),
                span.bodyStart() + (int) (offset - span.generatedStart())));
            int line = 1;
            int column = 1;
            for (int i = 0; i < position; i++) {
                if (body.charAt(i) == '\n') {
                    line++;
                    column = 1;
                } else {
                    column++;
                }
            }
            // Keep javac's generated-source line and original details for diagnosis.
            return "Body line " + line + ", column " + column
                + ": " + diagnostic.getMessage(null) + "\n" + original;
        }
        return original;
    }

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
        String className, String title, String description, String inputType, String outputType,
        Class<?> family, List<String> imports, List<String> sharedOperations,
        List<InputField> inputFields, String body
    ) {
        // Temporary dummy checkpoint(...) method lets javac attribute the author's code unchanged.
        String methodSource = executionMethod(inputType, outputType, body);
        String source = generateClass(
            className, title, description, inputType, outputType, family,
            imports, sharedOperations, inputFields, false,
            methodSource + "\nprivate void checkpoint(Object... values) {}"
        );
        int pass1BodyStart = locateBodyStart(source, methodSource, body);
        var pass1Generated = new GeneratedRoutine(source,
            pass1BodyStart < 0 || body.isEmpty()
                ? List.of()
                : List.of(new BodySpan(pass1BodyStart, pass1BodyStart + body.length(), 0)));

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
            requireValidSource(diagnostics, pass1Generated, body);
            var declaration = (ClassTree) unit.getTypeDecls().getFirst();
            var method = declaration.getMembers().stream()
                .filter(MethodTree.class::isInstance)
                .map(MethodTree.class::cast)
                .filter(m -> m.getName().contentEquals("execute"))
                .findFirst().orElseThrow();

            task.analyze();
            requireValidSource(diagnostics, pass1Generated, body);

            var trees = Trees.instance(task);
            var positions = trees.getSourcePositions();
            var segments = new ArrayList<Segment>();
            int bodyStart = source.indexOf(body,
                (int) positions.getStartPosition(unit, method.getBody()));
            if (bodyStart < 0) {
                throw new IllegalStateException("Cannot locate Routine body in generated source");
            }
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
                    (int) positions.getStartPosition(unit, statement)), retained,
                    start - bodyStart));
                start = (int) positions.getEndPosition(unit, statement);
            }

            segments.add(new Segment(source.substring(start, end), List.of(),
                start - bodyStart));
            return segments;

        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private void requireValidSource(
        DiagnosticCollector<JavaFileObject> diagnostics,
        GeneratedRoutine generated,
        String body
    ) {
        if (diagnostics.getDiagnostics().stream()
            .anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR)) {
            throw new AnalysisFailure(
                diagnostics.getDiagnostics().stream()
                    .map(d -> diagnosticText(d, generated, body))
                    .toList()
            );
        }
    }

    private static int locateBodyStart(String full, String method, String body) {
        if (body.isEmpty()) {
            return -1;
        }
        int methodStart = full.indexOf(method);
        int executeStart = method.indexOf(" execute(");
        if (methodStart < 0 || executeStart < 0) {
            return -1;
        }
        int relative = method.indexOf(body, executeStart);
        return relative < 0 ? -1 : methodStart + relative;
    }

    /**
     * Emits a fall-through {@code switch (__escoriaPosition)} inside {@link ResumableRoutine}.
     * Normal execution runs straight through in memory (passing Java references in {@code Object[]}
     * to the async recorder); recovery enters directly at the saved case with restored values.
     */
    private GeneratedRoutine generateResumableWithLocations(
        String className,
        String title,
        String description,
        String inputType,
        String outputType,
        Class<?> family,
        List<String> imports,
        List<String> sharedOperations,
        List<InputField> inputFields,
        String body
    ) {
        var segments = analyzeBody(
            className, title, description, inputType, outputType, family,
            imports, sharedOperations, inputFields, body
        );
        var bodySpans = new ArrayList<BodySpan>();

        var members = new StringBuilder("""
            @Override
            protected %s execute(%s input, Consumer<%s> output,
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

            int generatedStart = members.length();
            members.append(segment.body());
            bodySpans.add(new BodySpan(generatedStart, members.length(), segment.bodyOffset()));
            members.append('\n');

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

        String execution = members.toString();
        String full = generateClass(
            className, title, description, inputType, outputType, family,
            imports, sharedOperations, inputFields, true, execution
        );
        int executionStart = full.indexOf(execution);
        return new GeneratedRoutine(full, bodySpans.stream()
            .map(span -> new BodySpan(
                executionStart + span.generatedStart(),
                executionStart + span.generatedEnd(), span.bodyStart()
            )).toList());
    }

    private String generateResumable(
        String className,
        String title,
        String description,
        String inputType,
        String outputType,
        Class<?> family,
        List<String> imports,
        List<String> sharedOperations,
        List<InputField> inputFields,
        String body
    ) {
        return generateResumableWithLocations(
            className, title, description, inputType, outputType, family,
            imports, sharedOperations, inputFields, body
        ).source();
    }

    /** Reuses Core's classpath plus the writable compiled Routine classes directory (helps IDE runs). */
    private String classpath() {
        return System.getProperty("java.class.path")
            + File.pathSeparator
            + classes.toAbsolutePath();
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
     * Generate exactly the same Java as the usual compiler path while retaining
     * only the spans which originated in the editable body.
     */
    private GeneratedRoutine generatedForCompilation(
        RoutineSource source, String input, String output, Class<?> family, List<InputField> inputFields
    ) {
        if (source.resumable()) {
            return generateResumableWithLocations(
                source.className(), source.title(), source.description(), input, output, family,
                source.imports(), source.sharedOperations(), inputFields, source.body()
            );
        }
        String method = executionMethod(input, output, source.body());
        String full = generateClass(
            source.className(), source.title(), source.description(), input, output, family,
            source.imports(), source.sharedOperations(), inputFields, false, method
        );
        int start = locateBodyStart(full, method, source.body());
        if (start < 0) {
            return new GeneratedRoutine(full, List.of());
        }
        return new GeneratedRoutine(full,
            List.of(new BodySpan(start, start + source.body().length(), 0)));
    }

    /**
     * Generates and compiles {@code source} to {@code classes/}, serialized relative to other
     * compile requests. Newly compiled Routines are picked up on the next Core startup.
     */
    public synchronized CompilationResult compile(RoutineSource source)
        throws IOException {

        GeneratedRoutine generated;
        JavaFileObject unit;
        try {
            var inputFields = parseInputFields(source.inputFields());
            if (source.family() != null && !source.family().isBlank()) {
                if (!inputFields.isEmpty()) {
                    throw new IllegalArgumentException(
                        "Cannot declare custom inputFields when a Family is selected."
                    );
                }
                var info = core.getFamilies().get(source.family());
                if (info == null) {
                    throw new IllegalArgumentException("Unknown family: " + source.family());
                }
                generated = generatedForCompilation(source,
                    info.inputType().getCanonicalName(),
                    info.outputType().getCanonicalName(), info.type(), List.of());
            } else {
                String resolvedInput = inputFields.isEmpty()
                    ? source.inputType()
                    : simpleClassName(source.className()) + ".Input";
                generated = generatedForCompilation(source,
                    resolvedInput, source.outputType(), null, inputFields);
            }
            unit = sourceUnit(source.className(), generated.source());
        } catch (AnalysisFailure failure) {
            return new CompilationResult(false, failure.diagnostics);
        } catch (IllegalArgumentException failure) {
            return new CompilationResult(false, List.of(failure.toString()));
        }

        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();

        if (compiler == null) {
            throw new IllegalStateException("JDK compiler unavailable");
        }

        Files.createDirectories(classes);
        classFiles.retainLoadedNest(activeClass(source.className()));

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
                    .map(diagnostic -> diagnosticText(diagnostic, generated, source.body()))
                    .toList()
            );
        }
    }

    /**
     * Removes the class and its javac-generated nest from the writable classes directory.
     * Core keeps its startup discovery snapshot until restart.
     */
    synchronized void deleteCompiledRoutine(String className) throws IOException {
        classFiles.delete(className, activeClass(className));
    }

    private Class<?> activeClass(String className) {
        var operation = core.getOperations().get(className);
        return operation == null ? null : operation.type();
    }
}
