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
import java.util.logging.Level;
import java.util.logging.Logger;

import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.core.generic.GenericType;
import org.jdbi.v3.core.mapper.reflect.ConstructorMapper;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import escoria.protocol.DeclaredEvent;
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
        jdbi.registerRowMapper(ConstructorMapper.factory(DeclaredEvent.class));
        jdbi.registerRowMapper(StoredTrigger.class, (rs, ctx) -> new StoredTrigger(
            UUID.fromString(rs.getString("id")),
            rs.getString("name"),
            rs.getString("trigger_class"),
            rs.getString("config_json"),
            rs.getString("operation_class"),
            rs.getString("input_json"),
            rs.getInt("enabled") != 0
        ));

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

    // --- Triggers and declared events ---

    /** Raw SQLite row for a persisted trigger; decoded once into concrete Java types on startup. */
    record StoredTrigger(
        UUID id,
        String name,
        String triggerClass,
        String configJson,
        String operationClass,
        String inputJson,
        boolean enabled
    ) {}

    /** Decodes a stored JSON column directly into {@code type}, or returns {@code null} when absent. */
    <T> T decodeJson(String json, Class<T> type) {
        if (json == null || json.isBlank() || type == Void.class) {
            return null;
        }
        return mapper.readValue(json, type);
    }

    /** Inserts or updates a persisted trigger synchronously through the serialized writer. */
    void saveTrigger(Trigger<?> trigger) {
        UUID id = trigger.getId();
        String name = trigger.getName();
        String triggerClass = trigger.getClass().getName();
        Object config = trigger.getConfig();
        String operationClass = trigger.getOperationClass().getName();
        Object input = trigger.getInput();
        boolean enabled = trigger.isEnabled();

        submit(() -> {
            String configJson = config == null ? null : mapper.writeValueAsString(config);
            String inputJson = input == null ? null : mapper.writeValueAsString(input);
            jdbi.useHandle(handle -> handle.createUpdate("""
                INSERT INTO triggers (
                    id, name, trigger_class, config_json, operation_class, input_json, enabled
                ) VALUES (:id, :name, :triggerClass, :configJson, :operationClass, :inputJson, :enabled)
                ON CONFLICT(id) DO UPDATE SET
                    name = excluded.name,
                    trigger_class = excluded.trigger_class,
                    config_json = excluded.config_json,
                    operation_class = excluded.operation_class,
                    input_json = excluded.input_json,
                    enabled = excluded.enabled
                """)
                .bind("id", id.toString())
                .bind("name", name)
                .bind("triggerClass", triggerClass)
                .bind("configJson", configJson)
                .bind("operationClass", operationClass)
                .bind("inputJson", inputJson)
                .bind("enabled", enabled ? 1 : 0)
                .execute());
        }).join();
    }

    /** Updates a trigger's enabled flag synchronously through the serialized writer. */
    void setTriggerEnabled(UUID id, boolean enabled) {
        submit(() -> jdbi.useHandle(handle -> handle
            .createUpdate("UPDATE triggers SET enabled = :enabled WHERE id = :id")
            .bind("enabled", enabled ? 1 : 0)
            .bind("id", id.toString())
            .execute())).join();
    }

    /** Removes a persisted trigger by UUID. */
    void deleteTrigger(UUID id) {
        submit(() -> jdbi.useHandle(handle -> handle
            .createUpdate("DELETE FROM triggers WHERE id = :id")
            .bind("id", id.toString())
            .execute())).join();
    }

    /** Returns all persisted trigger rows ordered by name. */
    List<StoredTrigger> getStoredTriggers() {
        return jdbi.withHandle(handle -> handle
            .createQuery("SELECT * FROM triggers ORDER BY name, id")
            .mapTo(StoredTrigger.class)
            .list());
    }

    /** Declares or updates a named event for {@link EventTrigger}s. */
    void declareEvent(String name, String description) {
        declareEvents(List.of(new DeclaredEvent(name, description == null ? "" : description)));
    }

    /** Declares or updates multiple named events in a single transaction. */
    void declareEvents(List<DeclaredEvent> events) {
        if (events == null || events.isEmpty()) {
            return;
        }
        submit(() -> jdbi.useTransaction(handle -> {
            for (var event : events) {
                handle.createUpdate("""
                    INSERT INTO declared_events (name, description)
                    VALUES (:name, :description)
                    ON CONFLICT(name) DO UPDATE SET description = excluded.description
                    """)
                    .bind("name", event.name())
                    .bind("description", event.description() == null ? "" : event.description())
                    .execute();
            }
        })).join();
    }

    /** Returns all declared event names ordered alphabetically. */
    List<DeclaredEvent> getDeclaredEvents() {
        return jdbi.withHandle(handle -> handle
            .createQuery("SELECT name, description FROM declared_events ORDER BY name")
            .mapTo(DeclaredEvent.class)
            .list());
    }
}
