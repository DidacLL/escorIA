package escoria.core;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import escoria.protocol.RunDTO;
import tools.jackson.databind.JavaType;

class RunExecutor {

    private final Core core;

    private final Map<UUID, Run> activeRuns =
        new ConcurrentHashMap<>();

    RunExecutor(Core core) {
        this.core = core;
    }

    <I, O> UUID run(Class<? extends Operation<I, O>> type, I input) {
        var operation = constructOperation(type);
        return run(operation, input);
    }

    <I, O> UUID run(Operation<I, O> operation, I input) {
        synchronized (operation) {
            return start(new Run(operation, input));
        }
    }

    private UUID start(Run run) {
        UUID id = run.getId();

        run.thread = new Thread(() -> {
            try {
                run.execute();
            } finally {
                activeRuns.remove(id);
            }
        });

        activeRuns.put(id, run);

        try {
            run.thread.start();
        } catch (RuntimeException | Error failure) {
            activeRuns.remove(id);
            throw failure;
        }

        return id;
    }

    private <T extends Operation<?, ?>> T constructOperation(Class<T> type) {
        try {
            return type.getConstructor(Core.class).newInstance(core);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalArgumentException(
                "Cannot construct " + type.getName(), failure
            );
        }
    }

    void resume(RunDTO saved) {
        var entry = core.getOperations().entrySet().stream()
            .filter(e -> e.getKey().getName().equals(saved.operationClass()))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException(
                "Unknown Operation: " + saved.operationClass()
            ));

        if (!ResumableOperation.class.isAssignableFrom(entry.getKey())) {
            throw new IllegalStateException(
                "Operation does not support continuation: " + saved.operationClass()
            );
        }

        var database = core.getDatabase();
        var checkpoint = database.restoreCheckpoint(saved.checkpoint());
        var operation = constructOperation(entry.getKey());
        resume(operation, entry.getValue(), saved, checkpoint);
    }

    private <I, O> void resume(
        Operation<I, O> operation, JavaType type, RunDTO saved,
        Run.Checkpoint checkpoint
    ) {
        var database = core.getDatabase();
        I input = database.restoreValue(saved.input(), type.containedType(0));
        List<O> outputs = saved.intermediateOutputs().stream()
            .map(value -> database.<O>restoreValue(value, type.containedType(1)))
            .toList();

        start(new Run(saved.id(), operation, input, saved.startedAt(), outputs, checkpoint));
    }

    List<Run> getActiveRuns() {
        return List.copyOf(activeRuns.values());
    }

    Run getRun(UUID id) {
        return activeRuns.get(id);
    }
}
