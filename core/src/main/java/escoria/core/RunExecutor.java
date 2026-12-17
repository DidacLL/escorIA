package escoria.core;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

class RunExecutor {

    private final Core core;
    private final Database database;

    private final Map<UUID, Run> activeRuns =
        new ConcurrentHashMap<>();

    RunExecutor(Core core, Database database) {
        this.core = core;
        this.database = database;
    }

    <I, O> UUID run(Class<? extends Operation<I, O>> type, I input) {
        Operation<I, O> operation;

        try {
            var constructor = type.getDeclaredConstructor(Core.class);

            if (!constructor.trySetAccessible()) {
                throw new IllegalAccessException(type.getName());
            }

            operation = constructor.newInstance(core);

        } catch (ReflectiveOperationException exception) {
            throw new IllegalArgumentException(
                "Cannot construct Operation: " + type.getName(),
                exception
            );
        }

        return run(operation, input);
    }

    <I, O> UUID run(Operation<I, O> operation, I input) {
        UUID id = UUID.randomUUID();
        operation.prepare(input);

        try {
            Consumer<O> consumer = value -> {
                synchronized (operation) {
                    int index = operation.addIntermediateOutput(value);
                    database.recordIntermediateOutput(id, index, value);
                }
            };

            Thread thread = new Thread(
                () -> execute(id, operation, input, consumer)
            );

            Run run = new Run(id, operation, thread, consumer);

            activeRuns.put(id, run);
            thread.start();

            return id;

        } catch (RuntimeException | Error exception) {
            activeRuns.remove(id);
            operation.release();
            throw exception;
        }
    }

    private <I, O> void execute(
        UUID id,
        Operation<I, O> operation,
        I input,
        Consumer<O> consumer
    ) {
        Run run = activeRuns.get(id);

        run.startedAt = Instant.now();
        database.recordRun(run);

        try {
            operation.setOutput(operation.execute(input, consumer));
        } catch (Throwable exception) {
            run.exception = exception;
        } finally {
            run.finishedAt = Instant.now();

            database.finishRun(run).whenComplete((result, error) -> {
                activeRuns.remove(id, run);
                operation.release();
            });
        }
    }

    void saveCheckpoint(int position, Object[] values) {
        Thread thread = Thread.currentThread();

        Run run = activeRuns.values().stream()
            .filter(r -> r.getThread() == thread)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("No executing Run"));

        database.saveCheckpoint(run.getId(), position, values);
    }

    // Resume using the stored Run ID, input, continuation constructor
    // and recorded intermediate-output count rather than inserting a new Run.

    Run getRun(UUID id) {
        return activeRuns.get(id);
    }
}
