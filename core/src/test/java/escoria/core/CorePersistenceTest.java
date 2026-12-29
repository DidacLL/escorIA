package escoria.core;

import escoria.operations.document.DocumentTextExtract;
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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorePersistenceTest {

    @TempDir Path home;

    @Test
    void restartResumesOnlyEligibleRunsAndRecordingFailureDoesNotFailComputation() throws Exception {
        String name = "escoria.custom.PersistenceTest_" + UUID.randomUUID().toString().replace("-", "");
        String fault = "test_reject_intermediate_" + UUID.randomUUID().toString().replace("-", "");
        var recoveredId = UUID.randomUUID();
        var withoutCheckpoint = UUID.randomUUID();
        var alreadyFinished = UUID.randomUUID();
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
        Core core = new Core(home);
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
            core = new Core(home);
            core.start();
            assertTrue(core.getRunExecutor().getSessionSummaries().stream()
                .anyMatch(summary -> summary.id().equals(recoveredId)));
            var recovered = core.getRun(recoveredId);
            if (recovered != null) {
                assertEquals("from-checkpoint", recovered.<String>await());
                assertEquals(List.of("before-interruption"), recovered.getIntermediateOutputs());
            } else {
                var persistedRecovered = core.getDatabase().getRun(recoveredId);
                assertNotNull(persistedRecovered);
                assertEquals("from-checkpoint", persistedRecovered.output().asString());
                assertEquals(
                    List.of("before-interruption"),
                    persistedRecovered.intermediateOutputs().stream().map(node -> node.asString()).toList()
                );
            }
            assertNull(core.getRun(withoutCheckpoint));
            assertNull(core.getRun(alreadyFinished));
            assertNull(core.getRun(ordinaryOperation));
            assertTrue(core.getRunExecutor().getSessionSummaries().stream()
                .noneMatch(summary -> summary.id().equals(withoutCheckpoint)
                    || summary.id().equals(alreadyFinished)
                    || summary.id().equals(ordinaryOperation)));

            sql("""
                CREATE TRIGGER %s BEFORE INSERT ON intermediate_outputs
                WHEN NEW.value = '"core-persistence-intermediate"'
                BEGIN SELECT RAISE(FAIL, 'test intermediate write failure'); END
                """.formatted(fault));
            var running = core.getRunExecutor().runRaw(core.getOperations().get(name).type(), "ordinary", "test");
            assertEquals("ordinary-retained", running.<String>await());
            assertNull(running.getException());
            assertEquals(List.of("core-persistence-intermediate"), running.getIntermediateOutputs());

            // Stop immediately after computation is done. The writer must drain even though one write failed.
            core.stop();
            assertTrue(messages.stream().anyMatch(record -> "Database write failed".equals(record.getMessage())));

            core = new Core(home);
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

        }
    }

    record MatrixRecord(String name, double[][] matrix) {}

    @Test
    void historicalIntermediateOutputsPreserveNullElementsAndSnapshotsDetachArrays() throws Exception {
        var id = UUID.randomUUID();
        var database = new Database(home.resolve("escoria.db"));
        database.open();
        try {
            insert(id, DocumentTextExtract.class.getName(), Instant.now());
            database.recordIntermediateOutput(id, 0, "first").join();
            database.recordIntermediateOutput(id, 1, null).join();
            database.recordIntermediateOutput(id, 2, "third").join();

            List<String> outputs = database.getIntermediateOutputs(id, String.class);
            assertEquals(3, outputs.size());
            assertEquals("first", outputs.get(0));
            assertNull(outputs.get(1));
            assertEquals("third", outputs.get(2));
        } finally {
            database.close();
        }

        double[][] matrix = {{1.0, 2.0}, {3.0, 4.0}};
        var record = new MatrixRecord("scores", matrix);
        Object captured = Database.captureValue(record);
        Object[] checkpoint = Database.captureCheckpointValues(new Object[]{record});
        matrix[0][1] = 99.0;

        @SuppressWarnings("unchecked")
        var fields = (java.util.Map<String, Object>) captured;
        assertArrayEquals(new double[]{1.0, 2.0}, (double[]) ((Object[]) fields.get("matrix"))[0]);
        assertArrayEquals(new double[]{1.0, 2.0}, ((MatrixRecord) checkpoint[0]).matrix()[0]);

        assertThrows(IllegalArgumentException.class, () -> Database.captureValue(new Object()));
    }

    private void insert(UUID id, String type, Instant finish) throws Exception {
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

    private void sql(String query) throws Exception {
        try (var connection = DriverManager.getConnection(dbUrl());
             var statement = connection.createStatement()) {
            statement.executeUpdate(query);
        }
    }

    private String dbUrl() {
        return "jdbc:sqlite:" + home.resolve("escoria.db");
    }
}
