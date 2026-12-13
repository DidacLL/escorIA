package org.escoria.core;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.classgraph.ClassGraph;
import org.escoria.protocol.LocalProtocol.Event;
import org.escoria.protocol.LocalProtocol.OperationInfo;
import org.escoria.protocol.LocalProtocol.Routine;
import org.escoria.toolkit.Toolkit;

import javax.lang.model.SourceVersion;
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
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.BiFunction;

/** Resident application facilities, usable from ordinary Java without a frontend. */
public final class Core implements AutoCloseable {
    private final Path compiledClasses;
    private final Path routines;
    private final ObjectMapper types = new ObjectMapper();
    private final List<Class<? extends Operation<?, ?>>> operationClasses = findOperationClasses();
    private final List<OperationInfo> operations = operationClasses.stream().map(this::describe).toList();
    private record Execution(String operation, CompletableFuture<?> result) {}
    private final Map<UUID, Execution> executions = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<String, Event> pending = new LinkedHashMap<>();
    private final Map<String, CompletableFuture<Object>> replies = new LinkedHashMap<>();
    private final BiFunction<String, Object, CompletableFuture<Object>> interaction = this::requestInteraction;
    private final List<Consumer<Event>> listeners = new ArrayList<>();

    public Core(Path compiledClasses) {
        this(compiledClasses, compiledClasses.toAbsolutePath().getParent().getParent().resolve("routines"));
    }

    public Core(Path compiledClasses, Path routines) {
        this.compiledClasses = compiledClasses;
        this.routines = routines;
        Toolkit.configureInteraction(interaction);
    }

    /** Compile Java supplied as text; report the compiler's ordinary output to the caller. */
    public boolean compile(String className, String source, Writer diagnostics) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("The runtime does not include the Java compiler");
        Files.createDirectories(compiledClasses);
        var file = new SimpleJavaFileObject(URI.create("string:///" + className.replace('.', '/') + JavaFileObject.Kind.SOURCE.extension), JavaFileObject.Kind.SOURCE) {
            @Override public CharSequence getCharContent(boolean ignoreEncodingErrors) { return source; }
        };
        var classpath = System.getProperty("java.class.path") + java.io.File.pathSeparator + compiledClasses.toAbsolutePath();
        try (var files = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            return compiler.getTask(diagnostics, files, null, List.of("-classpath", classpath, "-d", compiledClasses.toString()), null, List.of(file)).call();
        }
    }

    /** Save editable declaration information and body, independently of compilation success. */
    public void saveRoutine(Routine routine) throws IOException {
        Path file = routineFile(routine.className());
        Files.createDirectories(routines);
        Properties data = new Properties();
        data.setProperty("className", routine.className());
        data.setProperty("inputType", routine.inputType());
        data.setProperty("outputType", routine.outputType());
        data.setProperty("interfaces", String.join(",", routine.interfaces()));
        data.setProperty("body", routine.body());
        try (var writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) { data.store(writer, null); }
    }

    public Routine routine(String className) throws IOException {
        Properties data = new Properties();
        try (var reader = Files.newBufferedReader(routineFile(className), StandardCharsets.UTF_8)) { data.load(reader); }
        String families = data.getProperty("interfaces", "");
        return new Routine(data.getProperty("className"), data.getProperty("inputType"), data.getProperty("outputType"),
                families.isEmpty() ? List.of() : List.of(families.split(",")), data.getProperty("body"));
    }

    public List<String> routines() throws IOException {
        if (!Files.isDirectory(routines)) return List.of();
        try (var files = Files.list(routines)) {
            return files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".properties"))
                    .map(n -> n.substring(0, n.length() - ".properties".length())).sorted().toList();
        }
    }

    public boolean compileRoutine(String className, Writer diagnostics) throws IOException {
        Routine routine = routine(className);
        int dot = className.lastIndexOf('.');
        String pkg = dot < 0 ? "" : "package " + className.substring(0, dot) + ";\n";
        String simpleName = className.substring(dot + 1);
        String implemented = routine.interfaces().isEmpty() ? "" : " implements " + String.join(", ", routine.interfaces());
        String source = pkg + "public class " + simpleName + " extends org.escoria.core.Operation<" + routine.inputType() + ", " + routine.outputType() + ">" + implemented + " {\n"
                + " public " + routine.outputType() + " execute(" + routine.inputType() + " input) {\n" + routine.body() + "\n }\n}";
        return compile(className, source, diagnostics);
    }

    private Path routineFile(String className) {
        if (className == null || !SourceVersion.isName(className)) throw new IllegalArgumentException("Invalid class name: " + className);
        return routines.resolve(className + ".properties");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<Class<? extends Operation<?, ?>>> findOperationClasses() {
        try (var scan = new ClassGraph().enableClassInfo().ignoreClassVisibility().scan()) {
            List<Class<? extends Operation<?, ?>>> classes = new ArrayList<>();
            for (Class<?> type : scan.getSubclasses(Operation.class.getName()).loadClasses()) {
                if (!publiclyAccessible(type) || Modifier.isAbstract(type.getModifiers())) continue;
                try { type.getConstructor(); classes.add((Class<? extends Operation<?, ?>>) (Class) type); }
                catch (NoSuchMethodException ignored) { /* Not directly invocable. */ }
            }
            return List.copyOf(classes);
        }
    }

    private static boolean publiclyAccessible(Class<?> type) {
        for (Class<?> current = type; current != null; current = current.getEnclosingClass()) {
            if (!Modifier.isPublic(current.getModifiers())) return false;
        }
        return true;
    }

    public List<Class<? extends Operation<?, ?>>> operationClasses() { return operationClasses; }
    public List<OperationInfo> operations() { return operations; }
    public Class<? extends Operation<?, ?>> operationClass(String name) {
        return operationClasses.stream().filter(type -> type.getName().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown Operation: " + name));
    }
    public Operation<?, ?> createOperation(String name) throws ReflectiveOperationException {
        return operationClass(name).getConstructor().newInstance();
    }

    private OperationInfo describe(Class<? extends Operation<?, ?>> type) {
        JavaType contract = types.getTypeFactory().constructType(type).findSuperType(Operation.class);
        JavaType input = contract.containedTypeOrUnknown(0), output = contract.containedTypeOrUnknown(1);
        Set<Class<?>> interfaces = new LinkedHashSet<>();
        collectInterfaces(type, interfaces);
        return new OperationInfo(type.getName(), input.toCanonical(), output.toCanonical(), fields(input, true), fields(output, false), interfaces.stream().map(Class::getName).toList(), null);
    }
    private static void collectInterfaces(Class<?> type, Set<Class<?>> found) {
        if (type == null) return;
        for (Class<?> item : type.getInterfaces()) if (found.add(item)) collectInterfaces(item, found);
        collectInterfaces(type.getSuperclass(), found);
    }
    private Map<String, String> fields(JavaType type, boolean input) {
        if (type.isContainerType() || type.isEnumType()) return Map.of();
        var description = input ? types.getDeserializationConfig().introspect(type) : types.getSerializationConfig().introspect(type);
        Map<String, String> fields = new LinkedHashMap<>();
        for (var property : description.findProperties())
            if (input ? property.couldDeserialize() : property.couldSerialize()) fields.put(property.getInternalName(), property.getPrimaryType().toCanonical());
        return fields;
    }

    /** Start independent work; completed entries retain identity and result, not the Operation. */
    public <I, O> UUID execute(Operation<I, O> operation, I input) {
        UUID id = UUID.randomUUID();
        CompletableFuture<O> future = CompletableFuture.supplyAsync(() -> operation.execute(input), executor);
        executions.put(id, new Execution(operation.getClass().getName(), future));
        return id;
    }
    public CompletableFuture<?> execution(UUID id) { return trackedExecution(id).result(); }
    public String operation(UUID id) { return trackedExecution(id).operation(); }
    public Set<UUID> executions() { return Set.copyOf(executions.keySet()); }
    private Execution trackedExecution(UUID id) {
        Execution execution = executions.get(id);
        if (execution == null) throw new IllegalArgumentException("Unknown execution: " + id);
        return execution;
    }

    /** Register a local delivery function and replay questions still awaiting responses. */
    public synchronized void addInteractionListener(Consumer<Event> listener) {
        listeners.add(listener);
        pending.values().forEach(listener);
    }
    public synchronized void removeInteractionListener(Consumer<Event> listener) { listeners.remove(listener); }
    public synchronized CompletableFuture<Object> requestInteraction(String type, Object value) {
        String id = UUID.randomUUID().toString();
        var future = new CompletableFuture<Object>();
        var event = new Event(id, type, value);
        replies.put(id, future);
        pending.put(id, event);
        listeners.forEach(listener -> listener.accept(event));
        return future;
    }
    public synchronized List<Event> pendingInteractions() { return List.copyOf(pending.values()); }
    public void reply(String id, Object value) {
        CompletableFuture<Object> future;
        synchronized (this) {
            future = replies.remove(id);
            if (future == null) throw new IllegalArgumentException("Unknown or completed request: " + id);
            pending.remove(id);
            listeners.forEach(listener -> listener.accept(new Event(id, "replied", null)));
        }
        future.complete(value);
    }
    @Override public void close() {
        List<CompletableFuture<Object>> waiting;
        synchronized (this) {
            waiting = List.copyOf(replies.values());
            replies.clear(); pending.clear();
        }
        waiting.forEach(future -> future.completeExceptionally(new IllegalStateException("Core stopped")));
        Toolkit.clearInteraction(interaction);
        executor.shutdown();
    }
}
