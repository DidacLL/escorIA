package escoria.proof.callable.runtime;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.Routine;
import escoria.proof.callable.api.RuntimeBindings;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Generates a complete Java compilation unit around a verbatim owner-authored execute() body,
 * compiles it with JDK 25 jdk.compiler, and loads it via a child URLClassLoader sharing the
 * parent application class loader.
 */
public final class RoutineGenerator {
    public record RoutineSpec(
            String stableId,
            String packageName,
            String className,
            String inputTypeExpr,
            String outputTypeExpr,
            String optionalFamilyExpr,
            List<String> imports,
            String verbatimExecuteBody) {}

    public record CompilationDiagnostic(
            Diagnostic.Kind kind,
            long generatedLine,
            long bodyLine,
            long column,
            String message) {}

    public record CompilationOutcome(
            boolean success,
            String generatedSource,
            int bodyStartLine,
            Path outputDir,
            List<CompilationDiagnostic> diagnostics) {}

    public record LoadedRoutine(
            Routine<?, ?> instance,
            Class<?> loadedClass,
            URLClassLoader classLoader,
            CompilationOutcome compilation) {}

    public CompilationOutcome compileSource(
            String packageName,
            String className,
            String fullSource,
            int bodyStartLine,
            Path workspaceDir) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("System JavaCompiler (jdk.compiler) is not available");
        }

        Path srcDir = workspaceDir.resolve("src");
        Path outDir = workspaceDir.resolve("classes");
        Path pkgDir = srcDir.resolve(packageName.replace('.', '/'));
        Files.createDirectories(pkgDir);
        Files.createDirectories(outDir);

        Path sourceFile = pkgDir.resolve(className + ".java");
        Files.writeString(sourceFile, fullSource, StandardCharsets.UTF_8);

        DiagnosticCollector<JavaFileObject> collector = new DiagnosticCollector<>();
        try (StandardJavaFileManager fm =
                compiler.getStandardFileManager(collector, Locale.ROOT, StandardCharsets.UTF_8)) {
            Iterable<? extends JavaFileObject> units =
                    fm.getJavaFileObjectsFromPaths(List.of(sourceFile));
            List<String> options = List.of(
                    "-d", outDir.toString(),
                    "-cp", System.getProperty("java.class.path"),
                    "-Xlint:unchecked,rawtypes");
            Boolean ok = compiler.getTask(null, fm, collector, options, null, units).call();

            List<CompilationDiagnostic> mapped = new ArrayList<>();
            for (Diagnostic<? extends JavaFileObject> d : collector.getDiagnostics()) {
                long genLine = d.getLineNumber();
                long bodyLine = (genLine > 0 && bodyStartLine > 0)
                        ? (genLine - bodyStartLine + 1)
                        : -1;
                mapped.add(new CompilationDiagnostic(
                        d.getKind(),
                        genLine,
                        bodyLine,
                        d.getColumnNumber(),
                        d.getMessage(Locale.ROOT)));
            }
            return new CompilationOutcome(Boolean.TRUE.equals(ok), fullSource, bodyStartLine, outDir, mapped);
        }
    }

    public CompilationOutcome compileRoutine(RoutineSpec spec, Path workspaceDir) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(spec.packageName()).append(";\n\n");
        for (String imp : spec.imports()) {
            sb.append("import ").append(imp).append(";\n");
        }
        if (!spec.imports().isEmpty()) {
            sb.append("\n");
        }
        sb.append("public final class ").append(spec.className()).append("\n");
        sb.append("        extends Routine<")
                .append(spec.inputTypeExpr())
                .append(", ")
                .append(spec.outputTypeExpr())
                .append(">");
        if (spec.optionalFamilyExpr() != null && !spec.optionalFamilyExpr().isBlank()) {
            sb.append("\n        implements ").append(spec.optionalFamilyExpr());
        }
        sb.append(" {\n");
        sb.append("    public ").append(spec.className()).append("(RuntimeBindings bindings) {\n");
        sb.append("        super(bindings);\n");
        sb.append("    }\n\n");
        sb.append("    @Override\n");
        sb.append("    protected ")
                .append(spec.outputTypeExpr())
                .append(" execute(")
                .append(spec.inputTypeExpr())
                .append(" input) throws Exception {\n");

        // Count 1-based line number where verbatim body starts
        int bodyStartLine = (int) sb.chars().filter(c -> c == '\n').count() + 1;
        sb.append(spec.verbatimExecuteBody());
        if (!spec.verbatimExecuteBody().endsWith("\n")) {
            sb.append("\n");
        }
        sb.append("    }\n");
        sb.append("}\n");

        return compileSource(
                spec.packageName(), spec.className(), sb.toString(), bodyStartLine, workspaceDir);
    }

    public LoadedRoutine compileAndLoad(
            RoutineSpec spec,
            Class<?> expectedFamilyOrNull,
            RuntimeBindings bindings,
            Path workspaceDir) throws Exception {
        CompilationOutcome outcome = compileRoutine(spec, workspaceDir);
        if (!outcome.success()) {
            throw new IllegalStateException(
                    "Compilation failed for Routine " + spec.stableId() + ": " + outcome.diagnostics());
        }
        URLClassLoader loader = new URLClassLoader(
                new URL[] { outcome.outputDir().toUri().toURL() },
                Operation.class.getClassLoader());
        try {
            String fqcn = spec.packageName() + "." + spec.className();
            Class<?> cls = Class.forName(fqcn, true, loader);
            if (!Routine.class.isAssignableFrom(cls)) {
                throw new IllegalStateException("Loaded class does not extend Routine: " + fqcn);
            }
            if (expectedFamilyOrNull != null && !expectedFamilyOrNull.isAssignableFrom(cls)) {
                throw new IllegalStateException(
                        "Loaded class " + fqcn + " does not implement " + expectedFamilyOrNull.getName());
            }
            Constructor<?> ctor = cls.getConstructor(RuntimeBindings.class);
            Routine<?, ?> instance = (Routine<?, ?>) ctor.newInstance(bindings);
            return new LoadedRoutine(instance, cls, loader, outcome);
        } catch (Throwable t) {
            loader.close();
            throw t;
        }
    }
}
