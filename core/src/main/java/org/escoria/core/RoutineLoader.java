package org.escoria.core;

import javax.tools.*;
import java.io.*;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/** Compile saved source afresh on startup, preserving source and reporting diagnostics. */
public final class RoutineLoader {
    private RoutineLoader() {}
    public static List<Operation<?, ?>> load(Path home) throws IOException {
        Path sources = home.resolve("routines"), classes = home.resolve("routine-classes");
        Files.createDirectories(sources); Files.createDirectories(classes);
        try (Stream<Path> paths = Files.walk(classes)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).filter(p -> !p.equals(classes)).toList()) Files.delete(path);
        }
        List<Path> sourceFiles;
        try (Stream<Path> paths = Files.walk(sources)) { sourceFiles = paths.filter(p -> p.toString().endsWith(".java")).sorted().toList(); }
        List<String> messages = new ArrayList<>();
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("A JDK is required to compile saved Routines");
        // Compile all saved classes together so Routines can refer to each other.
        if (!sourceFiles.isEmpty()) {
            var diagnostics = new DiagnosticCollector<JavaFileObject>();
            try (var manager = compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
                var units = manager.getJavaFileObjectsFromPaths(sourceFiles);
                boolean success = compiler.getTask(null, manager, diagnostics, List.of("-classpath", System.getProperty("java.class.path"), "-d", classes.toString(), "-encoding", "UTF-8"), null, units).call();
                // A broken source should not prevent unrelated valid Routines from starting.
                if (!success) {
                    for (Path source : sourceFiles) {
                        var retryDiagnostics = new DiagnosticCollector<JavaFileObject>();
                        compiler.getTask(null, manager, retryDiagnostics,
                            List.of("-classpath", classes + File.pathSeparator + System.getProperty("java.class.path"), "-sourcepath", sources.toString(), "-d", classes.toString(), "-encoding", "UTF-8"),
                            null, manager.getJavaFileObjectsFromPaths(List.of(source))).call();
                    }
                }
            }
            for (var d : diagnostics.getDiagnostics()) messages.add(d.getKind()+" " + d.getSource()+":"+d.getLineNumber()+":"+d.getColumnNumber()+" " + d.getMessage(Locale.ROOT));
        }
        List<Operation<?, ?>> operations = new ArrayList<>();
        var loader = new URLClassLoader(new java.net.URL[]{classes.toUri().toURL()}, Operation.class.getClassLoader());
        try (Stream<Path> paths = Files.walk(classes)) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".class") && !p.getFileName().toString().contains("$")).toList()) {
                String name = classes.relativize(path).toString().replace(File.separatorChar, '.').replaceAll("\\.class$", "");
                try {
                    Class<?> type = loader.loadClass(name);
                    if (Operation.class.isAssignableFrom(type) && !java.lang.reflect.Modifier.isAbstract(type.getModifiers()))
                        operations.add((Operation<?, ?>) type.getDeclaredConstructor().newInstance());
                } catch (ReflectiveOperationException | LinkageError e) { messages.add("Cannot instantiate " + name + ": " + e); }
            }
        }
        Files.write(home.resolve("routine-diagnostics.txt"), messages, StandardCharsets.UTF_8);
        return operations;
    }
}
