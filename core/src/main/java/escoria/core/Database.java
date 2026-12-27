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
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.core.generic.GenericType;
import org.jdbi.v3.core.mapper.reflect.ConstructorMapper;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DefaultTyping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;

/**
 * SQLite persistence layer for escorIA application data (Runs, intermediate outputs, Routine
 * sources, and additional concrete tables/methods added as real Operations require them).
 *
 * <p>Operations use ordinary Java file I/O under {@code ApplicationPaths.INFORMATION} and
 * {@code ApplicationPaths.CONFIGURATION} for owner files, and call methods on this class for
 * SQLite-backed application data rather than opening competing connections to {@code escoria.db}.
 *
 * <p>Uses SQLite in WAL mode with Jdbi Core and a single background writer thread: all JSON
 * encoding and SQL writes run asynchronously in submission order so recording never delays
 * Operation execution. Reads run directly on caller threads using Jdbi handles.
 *
 * <p>{@code Database} has no dependency on {@link Core} or class discovery; historical output
 * reads take the concrete {@code Class<O>} explicitly from the caller.
 */
public class Database {

    private static final Logger logger =
        Logger.getLogger(Database.class.getName());

    // Aggregates ordered intermediate outputs into a JSON array column so Jdbi maps RunDTO in one query.
    private static final String RUN_SELECT = """
        SELECT runs.*,
            (SELECT json_group_array(json(value) ORDER BY position)
             FROM intermediate_outputs WHERE run_id = runs.id)
            AS intermediate_outputs
        FROM runs
        """;

    private final Path path;

    /** Standard mapper for concrete Operation inputs, outputs and RunDTO JSON columns. */
    private final ObjectMapper mapper =
        JsonMapper.builder().build();

    /**
     * Separate mapper with default polymorphic typing used exclusively for heterogeneous
     * {@code Object[]} checkpoint payloads (restored only during startup recovery).
     */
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

    public Database(Path path) {
        this.path = path;
    }

    /** Opens SQLite (WAL + foreign keys), registers Jdbi mappers, initializes {@code schema.sql} and starts the writer. */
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
        jdbi.registerRowMapper(
            ConstructorMapper.factory(DeclaredEvent.class)
        );

        // SQLite stores UUIDs, Instants and JSON payloads as TEXT columns.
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
        jdbi.registerColumnMapper(new GenericType<List<String>>() {},
            (row, column, context) -> {
                String value = row.getString(column);
                return value == null || value.isBlank()
                    ? List.of()
                    : mapper.readValue(value, new TypeReference<List<String>>() {});
            });
        jdbi.registerRowMapper(ConstructorMapper.factory(RunDTO.class));
        jdbi.registerRowMapper(ConstructorMapper.factory(RunSummary.class));

        String schema;
        try (var resource = Database.class.getResourceAsStream("/schema.sql")) {
            if (resource == null) {
                throw new IOException("Missing schema.sql");
            }
            schema = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
        }

        jdbi.useTransaction(handle -> {
            handle.createScript(schema).execute();
            var columns = handle.createQuery("PRAGMA table_info(routines)")
                .map((rs, ctx) -> rs.getString("name"))
                .list();
            if (!columns.contains("title")) {
                handle.execute(
                    "ALTER TABLE routines ADD COLUMN title TEXT NOT NULL DEFAULT ''"
                );
            }
            if (!columns.contains("description")) {
                handle.execute(
                    "ALTER TABLE routines ADD COLUMN description TEXT NOT NULL DEFAULT ''"
                );
            }
            if (!columns.contains("shared_operations")) {
                handle.execute(
                    "ALTER TABLE routines ADD COLUMN shared_operations TEXT NOT NULL DEFAULT '[]'"
                );
            }
        });

        writer = Executors.newSingleThreadExecutor();
    }

    /** Stops accepting new writes and drains queued recording tasks before returning. */
    public void close() {
        if (writer == null) {
            return;
        }
        boolean interrupted = Thread.interrupted();

        writer.shutdown();

        while (!writer.isTerminated()) {
            try {
                writer.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS);
            } catch (InterruptedException exception) {
                interrupted = true;
            }
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    // --- Asynchronous recording (JSON encoding + SQLite writes run on the writer thread) ---

    CompletableFuture<Void> recordRun(Run run) {
        var id = run.getId();
        var callerId = run.getCallerId();
        var className = run.getOperation().getClass().getName();
        var input = run.getInput();
        var startedAt = run.getStartedAt();

        return submit(() -> {
            String json = encodeOrNull(input, "input", id);

            jdbi.useHandle(handle -> handle.createUpdate("""
                INSERT INTO runs (
                    id, caller_id, operation_class, input, started_at
                ) VALUES (:id, :callerId, :className, :input, :startedAt)
                """)
                .bind("id", id.toString())
                .bind("callerId", callerId)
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
            String json = encodeOrNull(output, "intermediate output", id);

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
        var output = run.getOutput();
        var finishedAt = run.getFinishedAt();
        var exception = run.getException();

        return submit(() -> {
            String json = exception == null ? encodeOrNull(output, "output", id) : null;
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

    /** Isolates JSON serialization failures so Run lifecycle rows (started_at/finished_at) are still recorded. */
    private String encodeOrNull(Object value, String field, UUID id) {
        try {
            return mapper.writeValueAsString(value);
        } catch (RuntimeException failure) {
            logger.log(Level.WARNING, "Cannot serialize Run " + field + " for " + id, failure);
            return null;
        }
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

    // --- Startup recovery helpers ---

    Run.Checkpoint restoreCheckpoint(JsonNode checkpoint) {
        return checkpointMapper.treeToValue(checkpoint, Run.Checkpoint.class);
    }

    <T> T restoreValue(JsonNode value, Class<T> type) {
        if (value == null || value.isNull()) {
            return null;
        }
        return mapper.treeToValue(value, type);
    }

    // --- Editable Routine sources ---

    /** Inserts or updates an editable Routine source in SQLite on the writer thread. */
    public CompletableFuture<Void> saveRoutine(RoutineSource source) {
        var imports = source.imports() == null ? List.<String>of() : source.imports();
        var sharedOperations = source.sharedOperations() == null
            ? List.<String>of() : source.sharedOperations();

        return submit(() -> {
            String importsJson = mapper.writeValueAsString(imports);
            String sharedOperationsJson = mapper.writeValueAsString(sharedOperations);

            jdbi.useHandle(handle -> handle.createUpdate("""
                INSERT INTO routines (
                    class_name, title, description, family, input_type, output_type, resumable, imports, shared_operations, body
                ) VALUES (:className, :title, :description, :family, :inputType, :outputType,
                          :resumable, :imports, :sharedOperations, :body)
                ON CONFLICT(class_name) DO UPDATE SET
                    title = excluded.title,
                    description = excluded.description,
                    family = excluded.family,
                    input_type = excluded.input_type,
                    output_type = excluded.output_type,
                    resumable = excluded.resumable,
                    imports = excluded.imports,
                    shared_operations = excluded.shared_operations,
                    body = excluded.body
                """)
                .bind("className", source.className())
                .bind("title", source.title() == null ? "" : source.title())
                .bind("description", source.description() == null ? "" : source.description())
                .bind("family", source.family())
                .bind("inputType", source.inputType())
                .bind("outputType", source.outputType())
                .bind("resumable", source.resumable())
                .bind("imports", importsJson)
                .bind("sharedOperations", sharedOperationsJson)
                .bind("body", source.body())
                .execute());
        });
    }

    /** Removes editable source without affecting any recorded Runs. */
    CompletableFuture<Void> deleteRoutine(String className) {
        return submit(() -> jdbi.useHandle(handle -> handle
            .createUpdate("DELETE FROM routines WHERE class_name = :name")
            .bind("name", className)
            .execute()));
    }

    /** Returns the saved Routine source for {@code className}, or {@code null} if not found. */
    public RoutineSource getRoutine(String className) {
        return jdbi.withHandle(handle -> handle
            .createQuery("SELECT * FROM routines WHERE class_name = :name")
            .bind("name", className)
            .mapTo(RoutineSource.class)
            .findOne()
            .orElse(null));
    }

    /** Returns all saved Routine sources ordered by class name. */
    public List<RoutineSource> getRoutines() {
        return jdbi.withHandle(handle -> handle
            .createQuery("SELECT * FROM routines ORDER BY class_name")
            .mapTo(RoutineSource.class)
            .list());
    }

    // --- Historical Run output reads (for cross-session lookup by saved Run UUID) ---

    /**
     * Reads a recorded final output by Run UUID and concrete output class.
     * Returns {@code null} if the Run does not exist or has no recorded output yet (so a resumed
     * Routine can check whether a previously started sub-Operation already produced a result).
     */
    public <O> O getOutput(UUID id, Class<O> type) {
        String json = jdbi.withHandle(handle -> handle.createQuery("""
            SELECT output FROM runs
            WHERE id = :id AND output IS NOT NULL
            """)
            .bind("id", id.toString())
            .mapTo(String.class)
            .findOne()
            .orElse(null));

        if (json == null) {
            return null;
        }

        return mapper.readValue(json, type);
    }

    /** Reads recorded intermediate outputs for a Run in publication order. */
    public <O> List<O> getIntermediateOutputs(UUID id, Class<O> type) {
        return jdbi.withHandle(handle -> handle.createQuery("""
            SELECT value FROM intermediate_outputs
            WHERE run_id = :id ORDER BY position
            """)
            .bind("id", id.toString())
            .mapTo(String.class)
            .list())
            .stream()
            .map(json -> mapper.readValue(json, type))
            .toList();
    }

    // TODO: Verify write-failure behaviour and shutdown cutoff against real concurrent Runs (see TECHDEBT.md).
    private CompletableFuture<Void> submit(Runnable task) {
        CompletableFuture<Void> recording;

        try {
            recording = CompletableFuture.runAsync(task, writer);
        } catch (RejectedExecutionException exception) {
            recording = CompletableFuture.failedFuture(exception);
        }

        return recording.whenComplete((result, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Database write failed", error);
            }
        });
    }

    /** Returns the recorded {@link RunDTO} for {@code id}, or {@code null} if not found. */
    public RunDTO getRun(UUID id) {
        return jdbi.withHandle(handle -> handle
            .createQuery(RUN_SELECT + " WHERE runs.id = :id")
            .bind("id", id.toString())
            .mapTo(RunDTO.class)
            .findOne()
            .orElse(null));
    }

    /** Returns unfinished Runs that saved a checkpoint, used once at Core startup for recovery. */
    public List<RunDTO> getInterruptedRunsWithCheckpoint() {
        return jdbi.withHandle(handle -> handle
            .createQuery(RUN_SELECT + """
                WHERE runs.finished_at IS NULL
                  AND runs.checkpoint IS NOT NULL
                """)
            .mapTo(RunDTO.class)
            .list());
    }

    /** Returns lightweight summaries for all recorded Runs without decoding JSON payloads, newest first. */
    public List<RunSummary> getRunSummaries() {
        return jdbi.withHandle(handle -> handle
            .createQuery("""
                SELECT id, caller_id, operation_class, started_at, finished_at,
                       exception IS NOT NULL AS failed
                FROM runs
                ORDER BY started_at DESC
                """)
            .mapTo(RunSummary.class)
            .list());
    }

    // --- Persisted Triggers and Declared Events ---

    record PersistedTrigger(
        UUID id,
        String triggerClass,
        String name,
        String operationClass,
        Object input,
        Object config,
        boolean enabled,
        boolean decoded
    ) {}

    record TriggerRow(
        UUID id,
        String triggerClass,
        String name,
        String operationClass,
        String inputJson,
        String configJson,
        boolean enabled
    ) {}

    void saveTrigger(
        UUID id,
        String triggerClass,
        String name,
        String operationClass,
        Object input,
        Object config,
        boolean enabled
    ) {
        submit(() -> {
            String inputJson = input == null ? null : mapper.writeValueAsString(input);
            String configJson = config == null ? null : mapper.writeValueAsString(config);

            jdbi.useHandle(handle -> handle.createUpdate("""
                INSERT INTO triggers (
                    id, trigger_class, name, operation_class, input, config, enabled
                ) VALUES (:id, :triggerClass, :name, :operationClass, :input, :config, :enabled)
                ON CONFLICT(id) DO UPDATE SET
                    trigger_class = excluded.trigger_class,
                    name = excluded.name,
                    operation_class = excluded.operation_class,
                    input = excluded.input,
                    config = excluded.config,
                    enabled = excluded.enabled
                """)
                .bind("id", id.toString())
                .bind("triggerClass", triggerClass)
                .bind("name", name)
                .bind("operationClass", operationClass)
                .bind("input", inputJson)
                .bind("config", configJson)
                .bind("enabled", enabled ? 1 : 0)
                .execute());
        }).join();
    }

    void deleteTrigger(UUID id) {
        submit(() -> jdbi.useHandle(handle -> handle
            .createUpdate("DELETE FROM triggers WHERE id = :id")
            .bind("id", id.toString())
            .execute())).join();
    }

    void setTriggerEnabled(UUID id, boolean enabled) {
        submit(() -> jdbi.useHandle(handle -> handle
            .createUpdate("UPDATE triggers SET enabled = :enabled WHERE id = :id")
            .bind("enabled", enabled ? 1 : 0)
            .bind("id", id.toString())
            .execute())).join();
    }

    List<TriggerRow> listTriggerRows() {
        return jdbi.withHandle(handle -> handle
            .createQuery("""
                SELECT id, trigger_class, name, operation_class, input, config, enabled
                FROM triggers
                ORDER BY name, id
                """)
            .map((rs, ctx) -> new TriggerRow(
                UUID.fromString(rs.getString("id")),
                rs.getString("trigger_class"),
                rs.getString("name"),
                rs.getString("operation_class"),
                rs.getString("input"),
                rs.getString("config"),
                rs.getInt("enabled") != 0
            ))
            .list());
    }

    TriggerRow getTriggerRow(UUID id) {
        return listTriggerRows().stream().filter(row -> row.id().equals(id)).findFirst().orElse(null);
    }

    List<PersistedTrigger> loadTriggers(
        Function<String, Class<?>> operationInputTypes,
        Function<String, Class<?>> triggerConfigTypes
    ) {
        return listTriggerRows().stream()
            .map(row -> {
                Class<?> inputType = operationInputTypes == null
                    ? null : operationInputTypes.apply(row.operationClass());
                Class<?> configType = triggerConfigTypes == null
                    ? null : triggerConfigTypes.apply(row.triggerClass());

                try {
                    Object input = decodeTriggerValue(row.inputJson(), inputType);
                    Object config = decodeTriggerValue(row.configJson(), configType);
                    return new PersistedTrigger(row.id(), row.triggerClass(), row.name(), row.operationClass(),
                        input, config, row.enabled(), true);
                } catch (RuntimeException failure) {
                    logger.log(Level.WARNING, "Cannot deserialize Trigger " + row.id(), failure);
                    return new PersistedTrigger(row.id(), row.triggerClass(), row.name(), row.operationClass(),
                        null, null, row.enabled(), false);
                }
            })
            .toList();
    }

    private Object decodeTriggerValue(String json, Class<?> targetType) {
        if (json == null || targetType == null || targetType == Void.class) {
            return null;
        }
        return mapper.readValue(json, targetType);
    }

    void declareEvent(String name, String description) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Event name must not be blank");
        }
        String normalizedName = name.strip();
        String desc = description == null ? "" : description;

        submit(() -> jdbi.useHandle(handle -> handle.createUpdate("""
            INSERT INTO declared_events (name, description)
            VALUES (:name, :description)
            ON CONFLICT(name) DO UPDATE SET
                description = excluded.description
            """)
            .bind("name", normalizedName)
            .bind("description", desc)
            .execute())).join();
    }

    List<DeclaredEvent> getDeclaredEvents() {
        return jdbi.withHandle(handle -> handle
            .createQuery("SELECT name, description FROM declared_events ORDER BY name")
            .mapTo(DeclaredEvent.class)
            .list());
    }
}
