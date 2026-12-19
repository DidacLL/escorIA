package escoria.core;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import escoria.protocol.RunDTO;

class RunExecutor {

    private final Core core;

    private final Map<UUID, Run> activeRuns =
        new ConcurrentHashMap<>();

    RunExecutor(Core core) {
        this.core = core;
    }

    <I, O> Run run(Class<? extends Operation<I, O>> type, I input) {
        return run(constructOperation(type), input);
    }

    <I, O> Run run(Operation<I, O> operation, I input) {
        return start(new Run(operation, input));
    }

    Run runRaw(Class<? extends Operation<?, ?>> type, Object input) {
        return start(new Run(constructOperation(type), input));
    }

    private Run start(Run run) {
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

        return run;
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
        var info = core.getOperations().get(saved.operationClass());
        if (info == null) {
            throw new IllegalArgumentException(
                "Unknown Operation: " + saved.operationClass()
            );
        }

        if (!ResumableOperation.class.isAssignableFrom(info.type())) {
            throw new IllegalStateException(
                "Operation does not support continuation: " + saved.operationClass()
            );
        }

        var database = core.getDatabase();
        var checkpoint = database.restoreCheckpoint(saved.checkpoint());
        var operation = constructOperation(info.type());
        Object input = database.restoreValue(saved.input(), info.inputType());
        List<Object> outputs = saved.intermediateOutputs().stream()
            .map(value -> (Object) database.restoreValue(value, info.outputType()))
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
