package escoria.core;

import java.io.IOException;
import java.util.List;

import escoria.protocol.CompilationResult;
import escoria.protocol.RoutineSource;

/** Coordinates editable Routine source with the executable files used at the next Core start. */
final class RoutineAuthoring {

    private final Database database;
    // Share the compiler monitor with direct callers of the existing compile API.
    private final RoutineCompiler compiler;

    RoutineAuthoring(Database database, RoutineCompiler compiler) {
        this.database = database;
        this.compiler = compiler;
    }

    List<RoutineSource> list() {
        return database.getRoutines();
    }

    void save(RoutineSource source) {
        synchronized (compiler) {
            saveDraft(source);
        }
    }

    CompilationResult compile(RoutineSource source) throws IOException {
        synchronized (compiler) {
            saveDraft(source);
            return compiler.compile(source);
        }
    }

    void delete(String className) throws IOException {
        if (className == null || className.isBlank()) {
            throw new IllegalArgumentException("A Routine class name is required.");
        }

        synchronized (compiler) {
            if (database.getRoutine(className) == null) return;
            // Keep the editable source if executable file removal fails so deletion can be retried.
            compiler.deleteCompiledRoutine(className);
            database.deleteRoutine(className).join();
        }
    }

    private void saveDraft(RoutineSource source) {
        // The owner can reopen the submitted draft even if compilation fails.
        database.saveRoutine(source).join();
    }
}
