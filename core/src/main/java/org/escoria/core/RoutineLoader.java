package org.escoria.core;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Compiles the owner's saved Java source and constructs its Operations at startup. */
public final class RoutineLoader {
    private RoutineLoader() {}

    public static List<Operation<?, ?>> load(Path home) throws IOException {
        Path sources = home.resolve("routines");
        Path classes = home.resolve("routine-classes");
        Files.createDirectories(sources);
        Files.createDirectories(classes);
        clearGeneratedClasses(classes);

        List<Path> sourceFiles;
        try (Stream<Path> paths = Files.walk(sources)) {
            sourceFiles = paths.filter(path -> path.toString().endsWith(".java")).sorted().toList();
        }
        List<String> diagnostics = new ArrayList<>();
        compile(sourceFiles, sources, classes, diagnostics);
        List<Operation<?, ?>> operations = instantiate(classes, diagnostics);
        Files.write(home.resolve("routine-diagnostics.txt"), diagnostics, StandardCharsets.UTF_8);
        return operations;
    }

    private static void clearGeneratedClasses(Path directory) throws IOException {
        // This directory belongs to the compiler; source files live separately and are never removed.
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).filter(p -> !p.equals(directory)).toList()) {
                Files.delete(path);
            }
        }
    }

    private static void compile(List<Path> sources, Path sourceDirectory, Path classes, List<String> messages)
            throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("A JDK is required to compile saved Routines");
        if (sources.isEmpty()) return;

        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var manager = compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            var options = List.of("-classpath", System.getProperty("java.class.path"), "-d", classes.toString(),
                    "-encoding", "UTF-8");
            boolean success = compiler.getTask(null, manager, diagnostics, options, null,
                    manager.getJavaFileObjectsFromPaths(sources)).call();
            if (!success) {
                // Retry separately so a broken unrelated source does not suppress working Routines.
                // The source path still permits ordinary references between saved classes.
                for (Path source : sources) {
                    var retryDiagnostics = new DiagnosticCollector<JavaFileObject>();
                    var retryOptions = List.of("-classpath", classes + File.pathSeparator + System.getProperty("java.class.path"),
                            "-sourcepath", sourceDirectory.toString(), "-d", classes.toString(), "-encoding", "UTF-8");
                    compiler.getTask(null, manager, retryDiagnostics, retryOptions, null,
                            manager.getJavaFileObjectsFromPaths(List.of(source))).call();
                }
            }
        }
        for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics.getDiagnostics()) {
            messages.add(diagnostic.getKind() + " " + diagnostic.getSource() + ":" + diagnostic.getLineNumber()
                    + ":" + diagnostic.getColumnNumber() + " " + diagnostic.getMessage(Locale.ROOT));
        }
    }

    private static List<Operation<?, ?>> instantiate(Path classes, List<String> messages) throws IOException {
        List<Operation<?, ?>> operations = new ArrayList<>();
        // Keep the loader alive: compiled Routines can load their nested and supporting classes later.
        var loader = new URLClassLoader(new URL[]{classes.toUri().toURL()}, Operation.class.getClassLoader());
        try (Stream<Path> paths = Files.walk(classes)) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".class")
                    && !p.getFileName().toString().contains("$")).sorted().toList()) {
                String name = classes.relativize(path).toString().replace(File.separatorChar, '.')
                        .replaceAll("\\.class$", "");
                try {
                    Class<?> type = loader.loadClass(name);
                    if (Operation.class.isAssignableFrom(type) && !Modifier.isAbstract(type.getModifiers())) {
                        operations.add((Operation<?, ?>) type.getDeclaredConstructor().newInstance());
                    }
                } catch (ReflectiveOperationException | LinkageError ex) {
                    messages.add("Cannot instantiate " + name + ": " + ex);
                }
            }
        }
        return operations;
    }
}
