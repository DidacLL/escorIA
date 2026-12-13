package org.escoria.core;

import io.github.classgraph.ClassGraph;

import java.lang.reflect.Modifier;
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
    private final List<Class<? extends Operation<?, ?>>> operationClasses = findOperationClasses();
    private record Execution(Operation<?, ?> operation, CompletableFuture<?> result) {}

    private final Map<UUID, Execution> executions = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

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
