package escoria.core;

import escoria.operations.document.DocumentTextExtract;
import escoria.protocol.ApplicationPaths;
import escoria.protocol.RoutineSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorePersistenceTest {

    @TempDir Path home;

    @Test
    void restartResumesOnlyEligibleRunsAndRecordingFailureDoesNotFailComputation() throws Exception {
        String previousRoot = System.getProperty("escoria.root");
        if (previousRoot == null) System.setProperty("escoria.root", home.toString());
        String name = "escoria.custom.PersistenceTest_" + UUID.randomUUID().toString().replace("-", "");
        String fault = "test_reject_intermediate_" + UUID.randomUUID().toString().replace("-", "");
        var recoveredId = UUID.randomUUID();
        var withoutCheckpoint = UUID.randomUUID();
        var alreadyFinished = UUID.randomUUID();
        UUID writerRunId = null;
        var ordinaryOperation = UUID.randomUUID();
        var messages = new ConcurrentLinkedQueue<LogRecord>();
        var recorder = Logger.getLogger(Database.class.getName());
        var handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                messages.add(record);
            }
            @Override public void flush() {}
            @Override public void close() {}
        };
        recorder.addHandler(handler);
        Core core = new Core();
        try {
            core.start();
            var source = new RoutineSource(name, "Persistence test fixture", "", null,
                String.class.getName(), String.class.getName(), true, List.of(), List.of(), """
                    var retained = input + "-retained";
                    output.accept("core-persistence-intermediate");
                    checkpoint(retained);
                    return retained;
                    """);
            var compilation = core.getRoutineAuthoring().compile(source);
            assertTrue(compilation.successful(), compilation.diagnostics()::toString);

            insert(recoveredId, name, null);
            insert(withoutCheckpoint, name, null);
            insert(alreadyFinished, name, Instant.now());
            insert(ordinaryOperation, DocumentTextExtract.class.getName(), null);
            var checkpoint = new Run.Checkpoint(1, new Object[]{"from-checkpoint"});
            var database = core.getDatabase();
            database.saveCheckpoint(recoveredId, checkpoint).join();
            database.saveCheckpoint(alreadyFinished, checkpoint).join();
            database.saveCheckpoint(ordinaryOperation, checkpoint).join();
            database.recordIntermediateOutput(recoveredId, 0, "before-interruption").join();

            core.stop();
            core = new Core();
            core.start();
            var recovered = core.getRun(recoveredId);
            assertNotNull(recovered);
            assertEquals("from-checkpoint", recovered.<String>await());
            assertEquals(List.of("before-interruption"), recovered.getIntermediateOutputs());
            assertNull(core.getRun(withoutCheckpoint));
            assertNull(core.getRun(alreadyFinished));
            assertNull(core.getRun(ordinaryOperation));

            sql("""
                CREATE TRIGGER %s BEFORE INSERT ON intermediate_outputs
                WHEN NEW.value = '"core-persistence-intermediate"'
                BEGIN SELECT RAISE(FAIL, 'test intermediate write failure'); END
                """.formatted(fault));
            var running = core.getRunExecutor().runRaw(core.getOperations().get(name).type(), "ordinary", "test");
            writerRunId = running.getId();
            assertEquals("ordinary-retained", running.<String>await());
            assertNull(running.getException());
            assertEquals(List.of("core-persistence-intermediate"), running.getIntermediateOutputs());

            // Stop immediately after computation is done. The writer must drain even though one write failed.
            core.stop();
            assertTrue(messages.stream().anyMatch(record -> "Database write failed".equals(record.getMessage())));

            core = new Core();
            core.start();
            var recorded = core.getDatabase().getRun(running.getId());
            assertNotNull(recorded);
            assertNotNull(recorded.finishedAt());
            assertEquals("ordinary-retained", recorded.output().asString());
            assertNull(recorded.exception());
            assertTrue(recorded.intermediateOutputs().isEmpty());
            assertNull(core.getRun(running.getId()));
            assertNull(core.getRun(recoveredId));
            assertEquals("from-checkpoint", core.getDatabase().getRun(recoveredId).output().asString());
            assertNull(core.getDatabase().getRun(withoutCheckpoint).finishedAt());
        } finally {
            core.stop();
            recorder.removeHandler(handler);
            try {
                sql("DROP TRIGGER IF EXISTS " + fault);
                cleanFixture(name, recoveredId, withoutCheckpoint, alreadyFinished, ordinaryOperation, writerRunId);
            } finally {
                if (previousRoot == null) System.clearProperty("escoria.root");
            }
        }
    }

    private static void cleanFixture(String name, UUID... ids) throws Exception {
        try (var connection = DriverManager.getConnection(dbUrl());
             var intermediate = connection.prepareStatement("DELETE FROM intermediate_outputs WHERE run_id = ?");
             var runs = connection.prepareStatement("DELETE FROM runs WHERE id = ?");
             var routine = connection.prepareStatement("DELETE FROM routines WHERE class_name = ?")) {
            for (UUID id : ids) {
                if (id == null) continue;
                intermediate.setString(1, id.toString());
                intermediate.executeUpdate();
                runs.setString(1, id.toString());
                runs.executeUpdate();
            }
            routine.setString(1, name);
            routine.executeUpdate();
        }
        java.nio.file.Files.deleteIfExists(ApplicationPaths.CLASSES.resolve(name.replace('.', '/') + ".class"));
    }


    private static void insert(UUID id, String type, Instant finish) throws Exception {
        try (var connection = DriverManager.getConnection(dbUrl());
             var statement = connection.prepareStatement("""
                 INSERT INTO runs(id, operation_class, input, started_at, finished_at)
                 VALUES (?, ?, ?, ?, ?)
                 """)) {
            statement.setString(1, id.toString());
            statement.setString(2, type);
            statement.setString(3, "\"starting-input\"");
            statement.setString(4, Instant.now().toString());
            statement.setString(5, finish == null ? null : finish.toString());
            statement.executeUpdate();
        }
    }

    private static void sql(String query) throws Exception {
        try (var connection = DriverManager.getConnection(dbUrl());
             var statement = connection.createStatement()) {
            statement.executeUpdate(query);
        }
    }

    private static String dbUrl() {
        return "jdbc:sqlite:" + ApplicationPaths.ROOT.resolve("escoria.db");
    }
}
