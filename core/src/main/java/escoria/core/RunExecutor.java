package escoria.core;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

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
        synchronized (operation) {
            Run run = new Run(operation, input);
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
