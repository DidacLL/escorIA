package escoria.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.jdbi.v3.core.Handle;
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

    /** Standard mapper for concrete Operation inputs, outputs and RunDTO JSON columns. */
    private static final ObjectMapper MAPPER =
        JsonMapper.builder().build();

    /**
     * Separate mapper with default polymorphic typing used exclusively for heterogeneous
     * {@code Object[]} checkpoint payloads (restored only during startup recovery).
     */
    private static final ObjectMapper CHECKPOINT_MAPPER =
        JsonMapper.builder()
            .activateDefaultTyping(
                BasicPolymorphicTypeValidator.builder()
                    .allowIfBaseType(Object.class)
                    .build(),
                DefaultTyping.OBJECT_AND_NON_CONCRETE
            )
            .build();

    private record WriteTask(Consumer<Handle> work, CompletableFuture<Void> future) {}

    private static final WriteTask SHUTDOWN_SENTINEL = new WriteTask(null, null);
    private static final int MAX_BATCH_DRAIN = 63;

    private final Path path;
    private final Object writeLifecycleLock = new Object();

    private Jdbi jdbi;
    private LinkedBlockingQueue<WriteTask> writeQueue;
    private Thread writerThread;
    private volatile boolean closing;

    public Database(Path path) {
        this.path = path;
    }

    /** Opens SQLite (WAL + foreign keys), registers Jdbi mappers, initializes {@code schema.sql} and starts the writer. */
    public void open() throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());

        var config = new SQLiteConfig();
        config.setJournalMode(SQLiteConfig.JournalMode.WAL);
        config.setSynchronous(SQLiteConfig.SynchronousMode.NORMAL);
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
                return value == null ? null : MAPPER.readTree(value);
            });
        jdbi.registerColumnMapper(new GenericType<List<JsonNode>>() {},
            (row, column, context) -> MAPPER.readValue(
                row.getString(column), new TypeReference<List<JsonNode>>() {}
            ));
        jdbi.registerColumnMapper(new GenericType<List<String>>() {},
            (row, column, context) -> {
                String value = row.getString(column);
                return value == null || value.isBlank()
                    ? List.of()
                    : MAPPER.readValue(value, new TypeReference<List<String>>() {});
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

        synchronized (writeLifecycleLock) {
            closing = false;
            writeQueue = new LinkedBlockingQueue<>();
            writerThread = new Thread(this::runWriter, "escoria-db-writer");
            writerThread.start();
        }
    }

    /** Stops accepting new writes, drains queued recording tasks, and closes the persistent writer handle. */
    public void close() {
        Thread threadToJoin;
        synchronized (writeLifecycleLock) {
            if (writerThread == null) {
                return;
            }
            if (!closing) {
                closing = true;
                writeQueue.add(SHUTDOWN_SENTINEL);
            }
            threadToJoin = writerThread;
        }

        boolean interrupted = Thread.interrupted();

        while (threadToJoin.isAlive()) {
            try {
                threadToJoin.join();
            } catch (InterruptedException exception) {
                interrupted = true;
            }
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void runWriter() {
        var batch = new ArrayList<WriteTask>(MAX_BATCH_DRAIN + 1);
        boolean shutdownRequested = false;

        try (Handle writerHandle = jdbi.open()) {
            while (!shutdownRequested) {
                batch.clear();
                WriteTask first;
                try {
                    first = writeQueue.take();
                } catch (InterruptedException interrupted) {
                    if (closing) {
                        writeQueue.drainTo(batch);
                        shutdownRequested = true;
                    }
                    first = null;
                }

                if (first != null) {
                    if (first == SHUTDOWN_SENTINEL) {
                        shutdownRequested = true;
                    } else {
                        batch.add(first);
                        writeQueue.drainTo(batch, MAX_BATCH_DRAIN);
                    }
                }

                int sentinelIndex = batch.indexOf(SHUTDOWN_SENTINEL);
                if (sentinelIndex >= 0) {
                    shutdownRequested = true;
                    batch.remove(sentinelIndex);
                }

                if (!batch.isEmpty()) {
                    executeBatch(writerHandle, batch);
                }
            }
        } catch (Throwable fatal) {
            logger.log(Level.SEVERE, "Database write failed", fatal);
            for (WriteTask task : batch) {
                if (task != SHUTDOWN_SENTINEL && !task.future().isDone()) {
                    task.future().completeExceptionally(fatal);
                }
            }
            WriteTask remaining;
            while ((remaining = writeQueue.poll()) != null) {
                if (remaining != SHUTDOWN_SENTINEL) {
                    remaining.future().completeExceptionally(fatal);
                }
            }
        }
    }

    private void executeBatch(Handle writerHandle, List<WriteTask> batch) {
        if (batch.size() == 1) {
            WriteTask task = batch.getFirst();
            try {
                task.work().accept(writerHandle);
                task.future().complete(null);
            } catch (Throwable failure) {
                logger.log(Level.WARNING, "Database write failed", failure);
                task.future().completeExceptionally(failure);
            }
            return;
        }

        var succeeded = new ArrayList<WriteTask>(batch.size());
        try {
            writerHandle.useTransaction(txHandle -> {
                for (WriteTask task : batch) {
                    try {
                        task.work().accept(txHandle);
                        succeeded.add(task);
                    } catch (Throwable failure) {
                        logger.log(Level.WARNING, "Database write failed", failure);
                        task.future().completeExceptionally(failure);
                    }
                }
            });
            for (WriteTask task : succeeded) {
                task.future().complete(null);
            }
        } catch (Throwable txFailure) {
            logger.log(Level.WARNING, "Database write failed", txFailure);
            for (WriteTask task : succeeded) {
                task.future().completeExceptionally(txFailure);
            }
            for (WriteTask task : batch) {
                if (!task.future().isDone()) {
                    task.future().completeExceptionally(txFailure);
                }
            }
        }
    }

    // --- Asynchronous recording (JSON encoding + SQLite writes run on the writer thread) ---

    CompletableFuture<Void> recordRun(Run run) {
        var id = run.getId();
        var callerId = run.getCallerId();
        var className = run.getOperation().getClass().getName();
        var input = run.getInput();
        var startedAt = run.getStartedAt();

        return submit(handle -> {
            String json = encodeOrNull(input, "input", id);

            handle.createUpdate("""
                INSERT INTO runs (
                    id, caller_id, operation_class, input, started_at
                ) VALUES (:id, :callerId, :className, :input, :startedAt)
                """)
                .bind("id", id.toString())
                .bind("callerId", callerId)
                .bind("className", className)
                .bind("input", json)
                .bind("startedAt", startedAt.toString())
                .execute();
        });
    }

    CompletableFuture<Void> recordIntermediateOutput(
        UUID id,
        int position,
        Object output
    ) {
        return submit(handle -> {
            String json = encodeOrNull(output, "intermediate output", id);

            handle.createUpdate("""
                INSERT INTO intermediate_outputs (
                    run_id, position, value
                ) VALUES (:id, :position, :value)
                """)
                .bind("id", id.toString())
                .bind("position", position)
                .bind("value", json)
                .execute();
        });
    }

    CompletableFuture<Void> finishRun(Run run) {
        var id = run.getId();
        var output = run.getOutput();
        var finishedAt = run.getFinishedAt();
        var exception = run.getException();

        return submit(handle -> {
            String json = exception == null ? encodeOrNull(output, "output", id) : null;
            String failure = exception == null ? null : exception.toString();

            handle.createUpdate("""
                UPDATE runs
                SET output = :output, finished_at = :finishedAt,
                    exception = :exception
                WHERE id = :id
                """)
                .bind("output", json)
                .bind("finishedAt", finishedAt.toString())
                .bind("exception", failure)
                .bind("id", id.toString())
                .execute();
        });
    }

    /** Isolates JSON serialization failures so Run lifecycle rows (started_at/finished_at) are still recorded. */
    private String encodeOrNull(Object value, String field, UUID id) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (RuntimeException failure) {
            logger.log(Level.WARNING, "Cannot serialize Run " + field + " for " + id, failure);
            return null;
        }
    }

    CompletableFuture<Void> saveCheckpoint(UUID id, Run.Checkpoint checkpoint) {
        return submit(handle -> {
            String json = CHECKPOINT_MAPPER.writeValueAsString(checkpoint);

            handle.createUpdate("""
                UPDATE runs SET checkpoint = :checkpoint WHERE id = :id
                """)
                .bind("checkpoint", json)
                .bind("id", id.toString())
                .execute();
        });
    }

    // --- Startup recovery helpers ---

    Run.Checkpoint restoreCheckpoint(JsonNode checkpoint) {
        return CHECKPOINT_MAPPER.treeToValue(checkpoint, Run.Checkpoint.class);
    }

    <T> T restoreValue(JsonNode value, Class<T> type) {
        if (value == null || value.isNull()) {
            return null;
        }
        return MAPPER.treeToValue(value, type);
    }

    // --- Editable Routine sources ---

    /** Inserts or updates an editable Routine source in SQLite on the writer thread. */
    public CompletableFuture<Void> saveRoutine(RoutineSource source) {
        var imports = source.imports() == null ? List.<String>of() : source.imports();
        var sharedOperations = source.sharedOperations() == null
            ? List.<String>of() : source.sharedOperations();

        return submit(handle -> {
            String importsJson = MAPPER.writeValueAsString(imports);
            String sharedOperationsJson = MAPPER.writeValueAsString(sharedOperations);

            handle.createUpdate("""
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
                .execute();
        });
    }

    /** Removes editable source without affecting any recorded Runs. */
    CompletableFuture<Void> deleteRoutine(String className) {
        return submit(handle -> handle
            .createUpdate("DELETE FROM routines WHERE class_name = :name")
            .bind("name", className)
            .execute());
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

        return MAPPER.readValue(json, type);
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
            .map(json -> MAPPER.readValue(json, type))
            .toList();
    }

    /** Submits an ordered write task to the persistent single-writer thread. */
    CompletableFuture<Void> submit(Consumer<Handle> work) {
        var future = new CompletableFuture<Void>();
        var task = new WriteTask(work, future);

        synchronized (writeLifecycleLock) {
            if (closing || writeQueue == null) {
                var rejected = new RejectedExecutionException("Database is closed");
                logger.log(Level.WARNING, "Database write failed", rejected);
                future.completeExceptionally(rejected);
                return future;
            }
            writeQueue.add(task);
        }

        return future;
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
        submit(handle -> {
            String inputJson = input == null ? null : MAPPER.writeValueAsString(input);
            String configJson = config == null ? null : MAPPER.writeValueAsString(config);

            handle.createUpdate("""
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
                .execute();
        }).join();
    }

    void deleteTrigger(UUID id) {
        submit(handle -> handle
            .createUpdate("DELETE FROM triggers WHERE id = :id")
            .bind("id", id.toString())
            .execute()).join();
    }

    void setTriggerEnabled(UUID id, boolean enabled) {
        submit(handle -> handle
            .createUpdate("UPDATE triggers SET enabled = :enabled WHERE id = :id")
            .bind("enabled", enabled ? 1 : 0)
            .bind("id", id.toString())
            .execute()).join();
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
        return MAPPER.readValue(json, targetType);
    }

    void declareEvent(String name, String description) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Event name must not be blank");
        }
        String normalizedName = name.strip();
        String desc = description == null ? "" : description;

        submit(handle -> handle.createUpdate("""
            INSERT INTO declared_events (name, description)
            VALUES (:name, :description)
            ON CONFLICT(name) DO UPDATE SET
                description = excluded.description
            """)
            .bind("name", normalizedName)
            .bind("description", desc)
            .execute()).join();
    }

    List<DeclaredEvent> getDeclaredEvents() {
        return jdbi.withHandle(handle -> handle
            .createQuery("SELECT name, description FROM declared_events ORDER BY name")
            .mapTo(DeclaredEvent.class)
            .list());
    }
}
