package org.escoria.core;

import io.github.classgraph.ClassGraph;

import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.Writer;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Keeps Operation objects and runs work independently of frontend connections. */
public final class Core implements AutoCloseable {
    private final Path compiledClasses;
    private final List<Class<? extends Operation<?, ?>>> operationClasses = findOperationClasses();
    private record Execution(Operation<?, ?> operation, CompletableFuture<?> result) {}

    private final Map<UUID, Execution> executions = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public Core(Path compiledClasses) {
        this.compiledClasses = compiledClasses;
    }

    /** Compile Java supplied as text; report the compiler's ordinary output to the caller. */
    public boolean compile(String className, String source, Writer diagnostics) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("The runtime does not include the Java compiler");
        Files.createDirectories(compiledClasses);
        var file = new SimpleJavaFileObject(
                URI.create("string:///" + className.replace('.', '/') + JavaFileObject.Kind.SOURCE.extension),
                JavaFileObject.Kind.SOURCE) {
            @Override public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
        var classpath = System.getProperty("java.class.path")
                + java.io.File.pathSeparator + compiledClasses.toAbsolutePath();
        try (var files = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            return compiler.getTask(diagnostics, files, null,
                    List.of("-classpath", classpath, "-d", compiledClasses.toString()), null, List.of(file)).call();
        }
    }

    /** Find concrete Operation classes on the application classpath without constructing them. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<Class<? extends Operation<?, ?>>> findOperationClasses() {
        try (var scan = new ClassGraph().enableClassInfo().ignoreClassVisibility().scan()) {
            List<Class<? extends Operation<?, ?>>> classes = new ArrayList<>();
            for (Class<?> type : scan.getSubclasses(Operation.class.getName()).loadClasses()) {
                if (!Modifier.isAbstract(type.getModifiers())) {
                    classes.add((Class<? extends Operation<?, ?>>) (Class) type);
                }
            }
            return List.copyOf(classes);
        }
    }

    public List<Class<? extends Operation<?, ?>>> operationClasses() {
        return operationClasses;
    }

    /** Start work with an ordinary Java input and retain its future for inspection. */
    public <I, O> UUID execute(Operation<I, O> operation, I input) {
        UUID id = UUID.randomUUID();
        CompletableFuture<O> future = CompletableFuture.supplyAsync(() -> operation.execute(input), executor);
        executions.put(id, new Execution(operation, future));
        return id;
    }

    public CompletableFuture<?> execution(UUID id) {
        return trackedExecution(id).result();
    }

    public Operation<?, ?> operation(UUID id) {
        return trackedExecution(id).operation();
    }

    public Set<UUID> executions() {
        return Set.copyOf(executions.keySet());
    }

    private Execution trackedExecution(UUID id) {
        Execution execution = executions.get(id);
        if (execution == null) throw new IllegalArgumentException("Unknown execution: " + id);
        return execution;
    }

    @Override public void close() {
        executor.shutdown();
    }
}
