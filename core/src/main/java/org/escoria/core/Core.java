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
import java.util.concurrent.atomic.AtomicReference;

/** Resident application facilities, usable from ordinary Java without a frontend. */
public final class Core implements AutoCloseable {
    private final Path compiledClasses;
    private final Path routines;
    private final Properties configuration = new Properties();
    private final ObjectMapper types = new ObjectMapper();
    private final List<Class<? extends Operation<?, ?>>> operationClasses = findOperationClasses();
    private final List<OperationInfo> operations = operationClasses.stream().map(this::describe).toList();
    private static final AtomicReference<Core> CURRENT = new AtomicReference<>();
    private static final ThreadLocal<Context> CONTEXT = new ThreadLocal<>();
    private static final class Context {
        final Core core;
        final UUID id;
        final boolean recovering;
        int nextOrder;
        Context(Core core, UUID id, boolean recovering) { this.core = core; this.id = id; this.recovering = recovering; }
    }
    private static final class Entry {
        volatile Run run;
        final CompletableFuture<Object> future = new CompletableFuture<>();
        Entry(Run run) { this.run = run; }
    }
    private final Map<UUID, Entry> executions = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final RunStore store;
    private final boolean retainCompleted;
    private volatile boolean stopping;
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
        try {
            Path home = routines.toAbsolutePath().getParent();
            Path settings = home.resolve("core.properties");
            if (Files.exists(settings)) try (var reader = Files.newBufferedReader(settings, StandardCharsets.UTF_8)) { configuration.load(reader); }
            retainCompleted = Boolean.parseBoolean(configuration.getProperty("runs.retainCompleted", "false"));
            Path storage = Path.of(configuration.getProperty("runs.directory", home.resolve("runs").toString()));
            if (!storage.isAbsolute()) storage = home.resolve(storage);
            store = new RunStore(storage);
            List<Run> savedRuns = store.load();
            if ("false".equalsIgnoreCase(configuration.getProperty("runs.retainCompleted"))) {
                Map<UUID, Run> byId = new HashMap<>();
                savedRuns.forEach(run -> byId.put(run.id(), run));
                Set<UUID> unfinishedRoots = new HashSet<>();
                for (Run run : savedRuns) {
                    Run root = run;
                    while (root.parentId() != null && byId.containsKey(root.parentId())) root = byId.get(root.parentId());
                    if (run.state().equals("running") || run.state().equals("interrupted")) unfinishedRoots.add(root.id());
                }
                Set<UUID> discarded = new HashSet<>();
                for (Run run : savedRuns) {
                    Run root = run;
                    while (root.parentId() != null && byId.containsKey(root.parentId())) root = byId.get(root.parentId());
                    if (!unfinishedRoots.contains(root.id()) && (root.state().equals("completed") || root.state().equals("failed"))) discarded.add(run.id());
                }
                for (UUID id : discarded) store.delete(id);
                savedRuns = savedRuns.stream().filter(run -> !discarded.contains(run.id())).toList();
            }
            for (Run saved : savedRuns) {
                Run restored = saved.state().equals("running") ? withState(saved, "interrupted", null, false, saved.failure()) : saved;
                Entry entry = new Entry(restored);
                executions.put(restored.id(), entry);
                if (restored.state().equals("completed")) {
                    if (restored.resultAvailable()) entry.future.complete(restored.result());
                    else entry.future.completeExceptionally(new IllegalStateException("Retained result is unavailable: " + restored.id()));
                } else if (restored.state().equals("failed")) {
                    entry.future.completeExceptionally(new IllegalStateException(restored.failure()));
                }
                if (saved != restored) store.save(restored);
            }
        } catch (IOException ex) { throw new java.io.UncheckedIOException(ex); }
        CURRENT.set(this);
        Toolkit.configureInteraction(interaction);
        resumeUnfinished();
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
        data.setProperty("resumable", Boolean.toString(routine.resumable()));
        try (var writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) { data.store(writer, null); }
    }

    public Routine routine(String className) throws IOException {
        Properties data = new Properties();
        try (var reader = Files.newBufferedReader(routineFile(className), StandardCharsets.UTF_8)) { data.load(reader); }
        String families = data.getProperty("interfaces", "");
        return new Routine(data.getProperty("className"), data.getProperty("inputType"), data.getProperty("outputType"),
                families.isEmpty() ? List.of() : List.of(families.split(",")), data.getProperty("body"), Boolean.parseBoolean(data.getProperty("resumable", "false")));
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
                + " public " + simpleName + "() { this.resumable = " + routine.resumable() + "; }\n"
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
                if (!Modifier.isAbstract(type.getModifiers())) classes.add((Class<? extends Operation<?, ?>>) (Class) type);
            }
            return List.copyOf(classes);
        }
    }

    /** Concrete Operation classes discovered without constructing instances. */
    public List<Class<? extends Operation<?, ?>>> operationClasses() { return operationClasses; }
    public List<OperationInfo> operations() { return operations; }
    public Class<? extends Operation<?, ?>> operationClass(String name) {
        return operationClasses.stream().filter(type -> type.getName().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown Operation: " + name));
    }
    public Operation<?, ?> createOperation(String name) throws ReflectiveOperationException {
        var constructor = operationClass(name).getDeclaredConstructor();
        if (!constructor.trySetAccessible()) throw new IllegalAccessException("Cannot access constructor: " + name);
        return constructor.newInstance();
    }

    private OperationInfo describe(Class<? extends Operation<?, ?>> type) {
        JavaType contract = types.getTypeFactory().constructType(type).findSuperType(Operation.class);
        JavaType input = contract.containedTypeOrUnknown(0), output = contract.containedTypeOrUnknown(1);
        Set<Class<?>> interfaces = new LinkedHashSet<>();
        collectInterfaces(type, interfaces);
        return new OperationInfo(type.getName(), input.toCanonical(), output.toCanonical(), fields(input, true), fields(output, false), interfaces.stream().map(Class::getName).toList(), documentation(type.getName()));
    }
    /** Read optional documentation packaged alongside an Operation or Toolkit class. */
    public String documentation(String className) {
        if (className == null || !SourceVersion.isName(className)) throw new IllegalArgumentException("Invalid class name: " + className);
        String resource = className.replace('.', '/') + ".md";
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        try (var stream = loader.getResourceAsStream(resource)) {
            return stream == null ? null : new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) { throw new java.io.UncheckedIOException(ex); }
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

    /** The resident Core is available to Java code executing inside it. */
    public static Core current() {
        Context context = CONTEXT.get();
        Core core = context == null ? CURRENT.get() : context.core;
        if (core == null) throw new IllegalStateException("Core is not running");
        return core;
    }

    /** Assign an ID and schedule the invocation without waiting for storage or execution. */
    public <I, O> UUID run(Operation<I, O> operation, I input) {
        Objects.requireNonNull(operation, "operation");
        Context parent = CONTEXT.get();
        if (parent != null && parent.core != this) parent = null;
        Entry entry;
        boolean recovering = false;
        synchronized (this) {
            if (stopping) throw new IllegalStateException("Core is stopping");
            UUID parentId = parent == null ? null : parent.id;
            int order = parent == null ? 0 : parent.nextOrder++;
            entry = parent != null && parent.recovering ? findChild(parentId, order) : null;
            if (entry == null) {
                if (parent != null && parent.recovering) {
                    boolean laterChild = executions.values().stream().map(e -> e.run)
                            .anyMatch(r -> parentId.equals(r.parentId()) && r.invocationOrder() > order);
                    if (laterChild) throw new IllegalStateException("Missing retained constituent " + order + " of " + parentId);
                }
                String configured = configuration.getProperty("operation." + operation.getClass().getName() + ".resumable");
                boolean resumable = parent == null ? (configured == null ? operation.resumable : Boolean.parseBoolean(configured))
                        : executions.get(parentId).run.resumable();
                UUID id = UUID.randomUUID();
                entry = new Entry(new Run(id, operation.getClass().getName(), input, true, "running", null, false,
                        null, parentId, order, resumable));
                executions.put(id, entry);
            } else {
                recovering = true;
            }
        }
        if (recovering) {
            Run previous = entry.run;
            if (!previous.operationClass().equals(operation.getClass().getName()) || !previous.inputAvailable()
                    || !store.matches(previous.input(), input)) {
                throw new IllegalStateException("Retained constituent does not match invocation " + previous.invocationOrder() + " of " + previous.parentId());
            }
            if (previous.state().equals("interrupted")) schedule(entry, operation, input, true);
        } else {
            schedule(entry, operation, input, false);
        }
        return entry.run.id();
    }

    private Entry findChild(UUID parent, int order) {
        return executions.values().stream().filter(e -> parent.equals(e.run.parentId()) && e.run.invocationOrder() == order)
                .findFirst().orElse(null);
    }

    private <I, O> void schedule(Entry entry, Operation<I, O> operation, I input, boolean recovering) {
        synchronized (entry) { entry.run = withState(entry.run, "running", null, false, null); }
        executor.submit(() -> {
            CONTEXT.set(new Context(this, entry.run.id(), recovering));
            try {
                if (entry.run.resumable()) {
                    synchronized (entry) {
                        if (stopping) return;
                        Run running = withState(entry.run, "running", null, false, null);
                        RunStore.Value recordedInput = persist(running);
                        if (recordedInput.available()) {
                            running = new Run(running.id(), running.operationClass(), recordedInput.value(), true,
                                    running.state(), null, false, null, running.parentId(), running.invocationOrder(), running.resumable());
                        }
                        entry.run = running;
                    }
                }
                if (stopping) return;
                O result = operation.execute(input);
                Context context = CONTEXT.get();
                synchronized (entry) {
                    if (context.recovering && executions.values().stream().map(e -> e.run)
                            .anyMatch(child -> context.id.equals(child.parentId()) && child.invocationOrder() >= context.nextOrder)) {
                        throw new IllegalStateException("Retained constituent invocation was not repeated by " + context.id);
                    }
                    if (stopping) return;
                    Run completed = withState(entry.run, "completed", result, true, null);
                    if (completed.resumable()) persist(completed);
                    else if (retainCompleted) {
                        try { persist(retained(completed)); }
                        catch (RuntimeException ex) { java.util.logging.Logger.getLogger(Core.class.getName()).log(java.util.logging.Level.WARNING, "Could not retain Run result", ex); }
                    }
                    entry.run = completed;
                    entry.future.complete(result);
                }
            } catch (Throwable failure) {
                synchronized (entry) {
                    if (stopping) return;
                    var details = new java.io.StringWriter();
                    failure.printStackTrace(new java.io.PrintWriter(details));
                    Run failed = withState(entry.run, "failed", null, false, details.toString());
                    if (failed.resumable() || retainCompleted) {
                        try { persist(retained(failed)); } catch (Throwable storageFailure) {
                            if (storageFailure != failure) failure.addSuppressed(storageFailure);
                        }
                    }
                    entry.run = failed;
                    entry.future.completeExceptionally(failure);
                }
            } finally { CONTEXT.remove(); }
        });
    }
    private void resumeUnfinished() {
        for (Entry entry : List.copyOf(executions.values())) {
            Run run = entry.run;
            if (run.parentId() != null || !run.resumable() || !run.state().equals("interrupted")) continue;
            if (!run.inputAvailable()) continue;
            try {
                Class<?> type = Class.forName(run.operationClass(), true, Thread.currentThread().getContextClassLoader());
                var constructor = type.getDeclaredConstructor();
                if (!constructor.trySetAccessible()) continue;
                @SuppressWarnings("unchecked") Operation<Object, Object> operation = (Operation<Object, Object>) constructor.newInstance();
                schedule(entry, operation, run.input(), true);
            } catch (ReflectiveOperationException | ClassCastException ignored) {
                // The Run remains visibly interrupted if its Operation cannot be recreated.
            }
        }
    }

    private static Run withState(Run run, String state, Object result, boolean available, String failure) {
        return new Run(run.id(), run.operationClass(), run.input(), run.inputAvailable(), state, result, available,
                failure, run.parentId(), run.invocationOrder(), run.resumable());
    }
    /** Optional history saves a completed result, without copying an ordinary Run input. */
    private static Run retained(Run run) {
        if (run.resumable()) return run;
        return new Run(run.id(), run.operationClass(), null, false, run.state(), run.result(), run.resultAvailable(),
                run.failure(), run.parentId(), run.invocationOrder(), false);
    }
    private RunStore.Value persist(Run run) {
        try { return store.save(run); } catch (IOException ex) { throw new java.io.UncheckedIOException(ex); }
    }
    public List<UUID> getRunIds() { return List.copyOf(executions.keySet()); }
    public Run getRun(UUID id) {
        Entry entry = executions.get(id);
        if (entry == null) throw new IllegalArgumentException("Unknown Run: " + id);
        return entry.run;
    }
    public Object getResult(UUID id) {
        Run run = getRun(id);
        if (run.state().equals("interrupted")) throw new IllegalStateException("Run is interrupted: " + id);
        return executions.get(id).future.join();
    }

    /** Compatibility with earlier local callers; new code uses Run IDs and getResult. */
    public <I, O> UUID execute(Operation<I, O> operation, I input) { return run(operation, input); }
    public CompletableFuture<?> execution(UUID id) { getRun(id); return executions.get(id).future; }
    public String operation(UUID id) { return getRun(id).operationClass(); }
    public Set<UUID> executions() { return Set.copyOf(executions.keySet()); }
    /** Register a local delivery function and replay questions still awaiting responses. */
    public synchronized void addInteractionListener(Consumer<Event> listener) {
        listeners.add(listener);
        pending.values().forEach(listener);
    }
    public synchronized void removeInteractionListener(Consumer<Event> listener) { listeners.remove(listener); }
    public synchronized CompletableFuture<Object> requestInteraction(String type, Object value) {
        String id = UUID.randomUUID().toString();
        var future = new CompletableFuture<Object>();
        Context context = CONTEXT.get();
        var event = new Event(id, type, value, context == null || context.core != this ? null : context.id.toString());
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
            stopping = true;
            waiting = List.copyOf(replies.values());
            replies.clear(); pending.clear();
        }
        waiting.forEach(future -> future.completeExceptionally(new IllegalStateException("Core stopped")));
        executions.values().forEach(entry -> entry.future.completeExceptionally(new IllegalStateException("Core stopped")));
        CURRENT.compareAndSet(this, null);
        Toolkit.clearInteraction(interaction);
        executor.shutdownNow();
    }
}
