package org.escoria.core;

import io.github.classgraph.ClassGraph;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Keeps Operation objects and runs work independently of frontend connections. */
public final class Core implements AutoCloseable {
    private final List<Operation<?, ?>> operations = new CopyOnWriteArrayList<>();
    private final List<Class<? extends Operation<?, ?>>> operationClasses = findOperationClasses();
    private final Map<UUID, CompletableFuture<?>> executions = new ConcurrentHashMap<>();
    private final Map<UUID, Operation<?, ?>> executionOperations = new ConcurrentHashMap<>();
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

    /** Add an already constructed Operation; Java code can also call it directly. */
    public void add(Operation<?, ?> operation) {
        operations.add(Objects.requireNonNull(operation));
    }

    public List<Operation<?, ?>> operations() {
        return List.copyOf(operations);
    }

    /** Start work with an ordinary Java input and retain its future for inspection. */
    public <I, O> UUID execute(Operation<I, O> operation, I input) {
        UUID id = UUID.randomUUID();
        CompletableFuture<O> future = CompletableFuture.supplyAsync(() -> operation.execute(input), executor);
        executionOperations.put(id, operation);
        executions.put(id, future);
        return id;
    }

    public CompletableFuture<?> execution(UUID id) {
        CompletableFuture<?> future = executions.get(id);
        if (future == null) throw new IllegalArgumentException("Unknown execution: " + id);
        return future;
    }

    public Operation<?, ?> operation(UUID id) {
        Operation<?, ?> operation = executionOperations.get(id);
        if (operation == null) throw new IllegalArgumentException("Unknown execution: " + id);
        return operation;
    }

    public Map<UUID, CompletableFuture<?>> executions() {
        return Map.copyOf(executions);
    }

    @Override public void close() {
        executor.shutdown();
    }
}
