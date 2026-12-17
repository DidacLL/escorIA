package escoria.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class Database {

    private static final Logger logger =
        Logger.getLogger(Database.class.getName());

    private final Path path;

    private final ObjectMapper mapper =
        JsonMapper.builder().build();

    private Connection connection;
    private ExecutorService writer;

    public Database(Path path) {
        this.path = path;
    }

    public void open() throws IOException, SQLException {
        Files.createDirectories(
            path.toAbsolutePath().getParent()
        );

        connection = DriverManager.getConnection(
            "jdbc:sqlite:" + path.toAbsolutePath()
        );

        try (var statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode = WAL");
            statement.execute("PRAGMA foreign_keys = ON");

            statement.execute("""
                CREATE TABLE IF NOT EXISTS runs (
                    id TEXT PRIMARY KEY,
                    operation_class TEXT NOT NULL,
                    input TEXT,
                    output TEXT,
                    started_at TEXT,
                    finished_at TEXT,
                    exception TEXT,
                    checkpoint_position INTEGER,
                    checkpoint_values TEXT
                )
                """);

            statement.execute("""
                CREATE TABLE IF NOT EXISTS intermediate_outputs (
                    run_id TEXT NOT NULL,
                    position INTEGER NOT NULL,
                    value TEXT,
                    PRIMARY KEY (run_id, position),
                    FOREIGN KEY (run_id) REFERENCES runs(id)
                )
                """);
        }

        writer = Executors.newSingleThreadExecutor();
    }

    public void close() throws SQLException {
        writer.close();
        connection.close();
    }

    CompletableFuture<Void> recordRun(Run run) {
        var id = run.getId();
        var operation = run.getOperation();
        var className = operation.getClass().getName();
        var input = operation.getInput();
        var startedAt = run.getStartedAt();

        return submit(() -> write("""
            INSERT INTO runs (
                id, operation_class, input, started_at
            ) VALUES (?, ?, ?, ?)
            """,
            id.toString(),
            className,
            mapper.writeValueAsString(input),
            startedAt.toString()
        ));
    }

    CompletableFuture<Void> recordIntermediateOutput(
        UUID id,
        int position,
        Object output
    ) {
        return submit(() -> write("""
            INSERT INTO intermediate_outputs (
                run_id, position, value
            ) VALUES (?, ?, ?)
            """,
            id.toString(),
            position,
            mapper.writeValueAsString(output)
        ));
    }

    CompletableFuture<Void> finishRun(Run run) {
        var id = run.getId();
        var output = run.getOperation().getOutput();
        var finishedAt = run.getFinishedAt();
        var exception = run.getException();

        return submit(() -> write("""
            UPDATE runs
            SET output = ?, finished_at = ?, exception = ?
            WHERE id = ?
            """,
            exception == null
                ? mapper.writeValueAsString(output)
                : null,
            finishedAt.toString(),
            exception == null
                ? null
                : exception.toString(),
            id.toString()
        ));
    }

    CompletableFuture<Void> saveCheckpoint(
        UUID id,
        int position,
        Object[] values
    ) {
        return submit(() -> write("""
            UPDATE runs
            SET checkpoint_position = ?,
                checkpoint_values = ?
            WHERE id = ?
            """,
            position,
            mapper.writeValueAsString(values),
            id.toString()
        ));
    }

    private CompletableFuture<Void> submit(Runnable task) {
        CompletableFuture<Void> recording;

        try {
            recording = CompletableFuture.runAsync(task, writer);
        } catch (RuntimeException exception) {
            recording = CompletableFuture.failedFuture(exception);
        }

        return recording.whenComplete((result, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Database write failed", error);
            }
        });
    }

    private void write(String sql, Object... parameters) {
        try (var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }

            statement.executeUpdate();

        } catch (SQLException exception) {
            throw new CompletionException(exception);
        }
    }

    // Historical Run queries through separate read connections.
    // Interrupted Run and checkpoint retrieval.
}
