package org.escoria.core;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Executes supplied Operations independently of frontend connections. */
public final class Core implements AutoCloseable {
    private final Map<String, Operation<?, ?>> operations;
    private final Map<UUID, CompletableFuture<Object>> executions = new ConcurrentHashMap<>();
    private final Map<UUID, String> executionOperations = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /** Operations are ordinary objects constructed by their application code. */
    public Core(Map<String, Operation<?, ?>> operations) {
        this.operations = Map.copyOf(operations);
    }

    public Map<String, Operation<?, ?>> operations() {
        return operations;
    }

    /** Starts an Operation with an ordinary Java input and retains its future for inspection. */
    @SuppressWarnings("unchecked")
    public UUID execute(String name, Object input) {
        Operation<?, ?> operation = operations.get(name);
        if (operation == null) throw new IllegalArgumentException("Unknown Operation: " + name);
        UUID id = UUID.randomUUID();
        CompletableFuture<Object> future = CompletableFuture.supplyAsync(
                () -> ((Operation<Object, Object>) operation).execute(input), executor);
        executionOperations.put(id, name);
        executions.put(id, future);
        return id;
    }

    public CompletableFuture<Object> execution(UUID id) {
        CompletableFuture<Object> future = executions.get(id);
        if (future == null) throw new IllegalArgumentException("Unknown execution: " + id);
        return future;
    }

    public String operation(UUID id) {
        String name = executionOperations.get(id);
        if (name == null) throw new IllegalArgumentException("Unknown execution: " + id);
        return name;
    }

    public Map<UUID, CompletableFuture<Object>> executions() {
        return Map.copyOf(executions);
    }

    @Override public void close() {
        executor.shutdown();
    }
}
