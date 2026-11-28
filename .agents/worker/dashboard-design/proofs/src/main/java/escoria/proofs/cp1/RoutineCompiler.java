package escoria.proofs.cp1;

import escoria.proofs.cp1.DiagnosticMapping.DiagnosticScope;
import escoria.proofs.cp1.DiagnosticMapping.GeneratedUnit;
import escoria.proofs.cp1.DiagnosticMapping.MappedDiagnostic;

import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

public final class RoutineCompiler {

    public static final String GENERATED_PACKAGE = "escoria.routines.generated";

    public record CompilationResult(
            boolean success,
            GeneratedUnit unit,
            List<MappedDiagnostic> diagnostics,
            Path outputDir
    ) {
    }

    private static final class InMemoryJavaSource extends SimpleJavaFileObject {
        private final String source;

        InMemoryJavaSource(String fqcn, String source) {
            super(URI.create("string:///" + fqcn.replace('.', '/') + Kind.SOURCE.extension), Kind.SOURCE);
            this.source = source;
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return source;
        }
    }

    public GeneratedUnit generate(String className, String returnType, String rawExecuteBody) {
        String normalizedBody = rawExecuteBody.replace("\r\n", "\n").replace('\r', '\n');
        String prologue = """
                package %s;

                import java.util.List;
                import java.util.Optional;

                public final class %s {
                    private final String routineId;

                    public %s(String routineId) {
                        this.routineId = routineId;
                    }

                    public %s call(String input) throws Exception {
                        return execute(input);
                    }

                    protected %s execute(String input) throws Exception {
                """.formatted(GENERATED_PACKAGE, className, className, returnType, returnType);

        int bodyStartCharOffset = prologue.length();
        int bodyStartLine = countLines(prologue) + 1; // prologue ends with '\n'
        int bodyLineCount = countLines(normalizedBody) + 1;
        int bodyEndLine = bodyStartLine + bodyLineCount - 1;
        int bodyEndCharOffset = bodyStartCharOffset + normalizedBody.length();

        String epilogue = """

                    }
                }
                """;
        String fullSource = prologue + normalizedBody + epilogue;
        return new GeneratedUnit(
                GENERATED_PACKAGE,
                className,
                fullSource,
                normalizedBody,
                bodyStartLine,
                bodyEndLine,
                0,
                bodyStartCharOffset,
                bodyEndCharOffset
        );
    }

    public CompilationResult compile(GeneratedUnit unit) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            return new CompilationResult(
                    false,
                    unit,
                    List.of(new MappedDiagnostic(
                            "ERROR",
                            DiagnosticScope.LOAD_VALIDATION,
                            "escoria.no.compiler",
                            "ToolProvider.getSystemJavaCompiler() returned null (jdk.compiler unavailable)",
                            null, null, null, null, null, null
                    )),
                    null
            );
        }

        Path outDir = Files.createTempDirectory("escoria-cp1-classes-");
        DiagnosticCollector<JavaFileObject> collector = new DiagnosticCollector<>();
        try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(collector, null, StandardCharsets.UTF_8)) {
            fileManager.setLocationFromPaths(StandardLocation.CLASS_OUTPUT, List.of(outDir));
            JavaFileObject sourceObj = new InMemoryJavaSource(unit.fqcn(), unit.fullSource());
            JavaCompiler.CompilationTask task = compiler.getTask(
                    null,
                    fileManager,
                    collector,
                    List.of("-Xlint:all", "-g"),
                    null,
                    List.of(sourceObj)
            );
            boolean ok = Boolean.TRUE.equals(task.call());
            List<MappedDiagnostic> mapped = collector.getDiagnostics().stream()
                    .map(d -> DiagnosticMapping.map(d, unit))
                    .toList();
            return new CompilationResult(ok, unit, mapped, outDir);
        }
    }

    public static void cleanupTempDir(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (var walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private static int countLines(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                count++;
            }
        }
        return count;
    }
}
