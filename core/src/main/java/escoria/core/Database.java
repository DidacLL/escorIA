package escoria.core;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.core.locator.ClasspathSqlLocator;
import org.jdbi.v3.core.mapper.reflect.ConstructorMapper;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class Database {

    private static final Logger logger =
        Logger.getLogger(Database.class.getName());

    private final Path path;

    private final ObjectMapper mapper =
        JsonMapper.builder().build();

    private Jdbi jdbi;
    private ExecutorService writer;

    public Database(Path path) {
        this.path = path;
    }

    public void open() throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());

        var config = new SQLiteConfig();
        config.setJournalMode(SQLiteConfig.JournalMode.WAL);
        config.enforceForeignKeys(true);

        var source = new SQLiteDataSource(config);
        source.setUrl("jdbc:sqlite:" + path.toAbsolutePath());

        jdbi = Jdbi.create(source);
        jdbi.registerRowMapper(
            ConstructorMapper.factory(RoutineCompiler.Source.class)
        );

        String schema = ClasspathSqlLocator.create()
            .getResource("schema.sql");

        jdbi.useTransaction(handle ->
            handle.createScript(schema).execute()
        );

        writer = Executors.newSingleThreadExecutor();
    }

    public void close() {
        writer.close();
    }

    // Recording is asynchronous and ordered by the single writer.
    // TODO: capture mutable inputs, outputs and checkpoint values at
    // publication rather than serializing changed values later.

    CompletableFuture<Void> recordRun(Run run) {
        var id = run.getId();
        var operation = run.getOperation();
        var className = operation.getClass().getName();
        var input = operation.getInput();
        var startedAt = run.getStartedAt();

        return submit(() -> jdbi.useHandle(handle -> handle.createUpdate("""
            INSERT INTO runs (
                id, operation_class, input, started_at
            ) VALUES (:id, :className, :input, :startedAt)
            """)
            .bind("id", id.toString())
            .bind("className", className)
            .bind("input", mapper.writeValueAsString(input))
            .bind("startedAt", startedAt.toString())
            .execute()));
    }

    CompletableFuture<Void> recordIntermediateOutput(
        UUID id,
        int position,
        Object output
    ) {
        return submit(() -> jdbi.useHandle(handle -> handle.createUpdate("""
            INSERT INTO intermediate_outputs (
                run_id, position, value
            ) VALUES (:id, :position, :value)
            """)
            .bind("id", id.toString())
            .bind("position", position)
            .bind("value", mapper.writeValueAsString(output))
            .execute()));
    }

    CompletableFuture<Void> finishRun(Run run) {
        var id = run.getId();
        var output = run.getOperation().getOutput();
        var finishedAt = run.getFinishedAt();
        var exception = run.getException();

        return submit(() -> jdbi.useHandle(handle -> handle.createUpdate("""
            UPDATE runs
            SET output = :output, finished_at = :finishedAt,
                exception = :exception
            WHERE id = :id
            """)
            .bind("output", exception == null
                ? mapper.writeValueAsString(output) : null)
            .bind("finishedAt", finishedAt.toString())
            .bind("exception", exception == null
                ? null : exception.toString())
            .bind("id", id.toString())
            .execute()));
    }

    CompletableFuture<Void> saveCheckpoint(
        UUID id,
        int position,
        Object[] values
    ) {
        return submit(() -> jdbi.useHandle(handle -> handle.createUpdate("""
            UPDATE runs
            SET checkpoint_position = :position,
                checkpoint_values = :values
            WHERE id = :id
            """)
            .bind("position", position)
            .bind("values", mapper.writeValueAsString(values))
            .bind("id", id.toString())
            .execute()));
    }

    Object[] restoreCheckpoint(String json, Type[] types) {
        var array = mapper.readTree(json);

        if (!array.isArray() || array.size() != types.length) {
            throw new IllegalArgumentException("Incompatible checkpoint");
        }

        Object[] values = new Object[types.length];

        for (int i = 0; i < types.length; i++) {
            var type = mapper.getTypeFactory().constructType(types[i]);
            values[i] = mapper.convertValue(array.get(i), type);
        }

        return values;
    }

    public CompletableFuture<Void> saveRoutine(RoutineCompiler.Source source) {
        return submit(() -> jdbi.useHandle(handle -> handle.createUpdate("""
            INSERT INTO routines (
                class_name, family, input_type, output_type, resumable, body
            ) VALUES (:className, :family, :inputType, :outputType,
                      :resumable, :body)
            ON CONFLICT(class_name) DO UPDATE SET
                family = excluded.family,
                input_type = excluded.input_type,
                output_type = excluded.output_type,
                resumable = excluded.resumable,
                body = excluded.body
            """)
            .bindMethods(source)
            .execute()));
    }

    public RoutineCompiler.Source getRoutine(String className) {
        return jdbi.withHandle(handle -> handle
            .createQuery("SELECT * FROM routines WHERE class_name = :name")
            .bind("name", className)
            .mapTo(RoutineCompiler.Source.class)
            .findOne()
            .orElse(null));
    }

    public List<RoutineCompiler.Source> getRoutines() {
        return jdbi.withHandle(handle -> handle
            .createQuery("SELECT * FROM routines ORDER BY class_name")
            .mapTo(RoutineCompiler.Source.class)
            .list());
    }

    // Read recorded values rather than the live Operation instance.
    // A completed execution's recording may still be pending.

    public <O> O getOutput(UUID id, Class<O> type) {
        return readOutput(id, mapper.getTypeFactory().constructType(type));
    }

    public <O> O getOutput(UUID id, TypeReference<O> type) {
        return readOutput(id, mapper.getTypeFactory().constructType(type.getType()));
    }

    private <O> O readOutput(UUID id, JavaType type) {
        String json = jdbi.withHandle(handle -> handle.createQuery("""
            SELECT output FROM runs
            WHERE id = :id AND output IS NOT NULL
            """)
            .bind("id", id.toString())
            .mapTo(String.class)
            .findOne()
            .orElseThrow(() -> new IllegalStateException(
                "No recorded output for Run: " + id
            )));

        return mapper.readValue(json, type);
    }

    public <O> List<O> getIntermediateOutputs(UUID id, Class<O> type) {
        return readIntermediateOutputs(
            id, mapper.getTypeFactory().constructType(type)
        );
    }

    public <O> List<O> getIntermediateOutputs(UUID id, TypeReference<O> type) {
        return readIntermediateOutputs(
            id, mapper.getTypeFactory().constructType(type.getType())
        );
    }

    private <O> List<O> readIntermediateOutputs(UUID id, JavaType type) {
        return jdbi.withHandle(handle -> handle.createQuery("""
            SELECT value FROM intermediate_outputs
            WHERE run_id = :id ORDER BY position
            """)
            .bind("id", id.toString())
            .mapTo(String.class)
            .list())
            .stream()
            .map(json -> mapper.<O>readValue(json, type))
            .toList();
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

    // Historical Run information queries.
    // Interrupted Run and checkpoint retrieval.
}
