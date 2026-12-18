package escoria.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.core.generic.GenericType;
import org.jdbi.v3.core.mapper.reflect.ConstructorMapper;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import escoria.protocol.RunDTO;
import escoria.protocol.RoutineSource;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DefaultTyping;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;

public class Database {

    private static final Logger logger =
        Logger.getLogger(Database.class.getName());

    private static final String RUN_SELECT = """
        SELECT runs.*,
            (SELECT json_group_array(json(value) ORDER BY position)
             FROM intermediate_outputs WHERE run_id = runs.id)
            AS intermediate_outputs
        FROM runs
        """;

    private final Core core;
    private final Path path;

    private final ObjectMapper mapper =
        JsonMapper.builder().build();

    // Only the owner's stored checkpoint values need polymorphic typing.
    private final ObjectMapper checkpointMapper =
        JsonMapper.builder()
            .activateDefaultTyping(
                BasicPolymorphicTypeValidator.builder()
                    .allowIfBaseType(Object.class)
                    .build(),
                DefaultTyping.OBJECT_AND_NON_CONCRETE
            )
            .build();

    private Jdbi jdbi;
    private ExecutorService writer;

    public Database(Core core, Path path) {
        this.core = core;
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
            ConstructorMapper.factory(RoutineSource.class)
        );

        // SQLite stores UUIDs, timestamps and JSON values as text.
        // Jdbi maps the record; Jackson decodes the JSON columns.
        jdbi.registerColumnMapper(UUID.class,
            (row, column, context) -> {
                String value = row.getString(column);
                return value == null ? null : UUID.fromString(value);
            });
        jdbi.registerColumnMapper(Instant.class,
            (row, column, context) -> {
                String value = row.getString(column);
                return value == null ? null : Instant.parse(value);
            });
        jdbi.registerColumnMapper(JsonNode.class,
            (row, column, context) -> {
                String value = row.getString(column);
                return value == null ? null : mapper.readTree(value);
            });
        jdbi.registerColumnMapper(new GenericType<List<JsonNode>>() {},
            (row, column, context) -> mapper.readValue(
                row.getString(column), new TypeReference<List<JsonNode>>() {}
            ));
        jdbi.registerRowMapper(ConstructorMapper.factory(RunDTO.class));

        String schema;
        try (var resource = Database.class.getResourceAsStream("/schema.sql")) {
            if (resource == null) {
                throw new IOException("Missing schema.sql");
            }
            schema = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
        }

        jdbi.useTransaction(handle ->
            handle.createScript(schema).execute()
        );

        writer = Executors.newSingleThreadExecutor();
    }

    public void close() {
        writer.close();
    }

    // Both JSON encoding and SQL writes run on the writer.

    CompletableFuture<Void> recordRun(Run run) {
        var id = run.getId();
        var className = run.getOperation().getClass().getName();
        var input = run.getOperation().getInput();
        var startedAt = run.getStartedAt();

        return submit(() -> {
            String json = mapper.writeValueAsString(input);

            jdbi.useHandle(handle -> handle.createUpdate("""
                INSERT INTO runs (
                    id, operation_class, input, started_at
                ) VALUES (:id, :className, :input, :startedAt)
                """)
                .bind("id", id.toString())
                .bind("className", className)
                .bind("input", json)
                .bind("startedAt", startedAt.toString())
                .execute());
        });
    }

    CompletableFuture<Void> recordIntermediateOutput(
        UUID id,
        int position,
        Object output
    ) {
        return submit(() -> {
            String json = mapper.writeValueAsString(output);

            jdbi.useHandle(handle -> handle.createUpdate("""
                INSERT INTO intermediate_outputs (
                    run_id, position, value
                ) VALUES (:id, :position, :value)
                """)
                .bind("id", id.toString())
                .bind("position", position)
                .bind("value", json)
                .execute());
        });
    }

    CompletableFuture<Void> finishRun(Run run) {
        var id = run.getId();
        var output = run.getOperation().getOutput();
        var finishedAt = run.getFinishedAt();
        var exception = run.getException();

        return submit(() -> {
            String json = exception == null ? mapper.writeValueAsString(output) : null;
            String failure = exception == null ? null : exception.toString();

            jdbi.useHandle(handle -> handle.createUpdate("""
                UPDATE runs
                SET output = :output, finished_at = :finishedAt,
                    exception = :exception
                WHERE id = :id
                """)
                .bind("output", json)
                .bind("finishedAt", finishedAt.toString())
                .bind("exception", failure)
                .bind("id", id.toString())
                .execute());
        });
    }

    CompletableFuture<Void> saveCheckpoint(UUID id, Run.Checkpoint checkpoint) {
        return submit(() -> {
            String json = checkpointMapper.writeValueAsString(checkpoint);

            jdbi.useHandle(handle -> handle.createUpdate("""
                UPDATE runs SET checkpoint = :checkpoint WHERE id = :id
                """)
                .bind("checkpoint", json)
                .bind("id", id.toString())
                .execute());
        });
    }

    Run.Checkpoint restoreCheckpoint(JsonNode checkpoint) {
        return checkpointMapper.treeToValue(checkpoint, Run.Checkpoint.class);
    }

    <T> T restoreValue(JsonNode value, JavaType type) {
        return mapper.convertValue(value, type);
    }

    public CompletableFuture<Void> saveRoutine(RoutineSource source) {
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

    public RoutineSource getRoutine(String className) {
        return jdbi.withHandle(handle -> handle
            .createQuery("SELECT * FROM routines WHERE class_name = :name")
            .bind("name", className)
            .mapTo(RoutineSource.class)
            .findOne()
            .orElse(null));
    }

    public List<RoutineSource> getRoutines() {
        return jdbi.withHandle(handle -> handle
            .createQuery("SELECT * FROM routines ORDER BY class_name")
            .mapTo(RoutineSource.class)
            .list());
    }

    // Read recorded values rather than the live Operation instance.
    // A completed execution's recording may still be pending.

    // Provisional: current contracts may differ from historical declarations.
    // Caller-inferred O is not statically checked against the recorded contract.
    // This adds a query and registry scan; a combined query is an alternative.
    private JavaType getOutputType(UUID id) {
        String className = jdbi.withHandle(handle -> handle
            .createQuery("""
                SELECT operation_class FROM runs
                WHERE id = :id
                """)
            .bind("id", id.toString())
            .mapTo(String.class)
            .findOne()
            .orElseThrow(() -> new IllegalArgumentException(
                "Unknown Run: " + id
            )));

        return core.getOperations().entrySet().stream()
            .filter(entry -> entry.getKey().getName().equals(className))
            .map(entry -> entry.getValue().containedType(1))
            .findFirst()
            .orElseThrow(() -> new IllegalStateException(
                "Unknown Operation: " + className
            ));
    }

    public <O> O getOutput(UUID id) {
        return readOutput(id, getOutputType(id));
    }

    public <O> List<O> getIntermediateOutputs(UUID id) {
        return readIntermediateOutputs(id, getOutputType(id));
    }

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
        } catch (RejectedExecutionException exception) {
            if (writer.isShutdown()) {
                return CompletableFuture.failedFuture(exception);
            }

            recording = CompletableFuture.failedFuture(exception);
        }

        return recording.whenComplete((result, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Database write failed", error);
            }
        });
    }

    public RunDTO getRun(UUID id) {
        return jdbi.withHandle(handle -> handle
            .createQuery(RUN_SELECT + " WHERE runs.id = :id")
            .bind("id", id.toString())
            .mapTo(RunDTO.class)
            .findOne()
            .orElse(null));
    }

    public List<RunDTO> getInterruptedRunsWithCheckpoint() {
        return jdbi.withHandle(handle -> handle
            .createQuery(RUN_SELECT + """
                WHERE runs.finished_at IS NULL
                  AND runs.checkpoint IS NOT NULL
                """)
            .mapTo(RunDTO.class)
            .list());
    }

    public List<RunDTO> getRuns() {
        return jdbi.withHandle(handle -> handle
            .createQuery(RUN_SELECT + """
                ORDER BY runs.started_at DESC
                """)
            .mapTo(RunDTO.class)
            .list());
    }
}
