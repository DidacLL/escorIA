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
        var operation = core.getDatabase().constructOperation(type, core, null);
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

    void saveCheckpoint() {
        Thread thread = Thread.currentThread();

        Run run = activeRuns.values().stream()
            .filter(r -> r.getThread() == thread)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("No executing Run"));

        core.getDatabase().saveCheckpoint(run.getId(), run.getOperation());
    }

    void resume(RunDTO saved) {
        var entry = core.getOperations().entrySet().stream()
            .filter(e -> e.getKey().getName().equals(saved.operationClass()))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException(
                "Unknown Operation: " + saved.operationClass()
            ));

        var operation = core.getDatabase().constructOperation(
            entry.getKey(), core, saved.checkpoint()
        );
        resume(operation, entry.getValue(), saved);
    }

    private <I, O> void resume(Operation<I, O> operation, JavaType type, RunDTO saved) {
        var database = core.getDatabase();
        I input = database.restoreValue(saved.input(), type.containedType(0));
        List<O> outputs = saved.intermediateOutputs().stream()
            .map(value -> database.<O>restoreValue(value, type.containedType(1)))
            .toList();

        start(new Run(saved.id(), operation, input, saved.startedAt(), outputs));
    }

    Run getRun(UUID id) {
        return activeRuns.get(id);
    }
}
