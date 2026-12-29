package escoria.core;

import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.TemporalAccessor;
import java.time.temporal.TemporalAmount;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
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
    private static final int MAX_BATCH_DRAIN = 255;
    private static final int MAX_IDLE_READERS = 8;

    private final Path path;
    private final Object writeLifecycleLock = new Object();

    private Jdbi jdbi;
    private LinkedBlockingQueue<WriteTask> writeQueue;
    private Thread writerThread;
    private volatile boolean closing;
    private Throwable writerFailure;

    // Recording statements belong exclusively to the single writer and its persistent handle.
    private final Map<String, PreparedStatement> recordingStatements = new LinkedHashMap<>();

    // Readers lease independent connections, keeping idle handles and their prepared output query warm.
    private final Object readerLock = new Object();
    private final ArrayDeque<Reader> idleReaders = new ArrayDeque<>();
    private boolean readersOpen;

    private static final class Reader implements AutoCloseable {
        private final Handle handle;
        private PreparedStatement outputQuery;
        private PreparedStatement intermediateOutputsQuery;

        private Reader(Handle handle) {
            this.handle = handle;
        }

        private PreparedStatement outputQuery() throws SQLException {
            if (outputQuery == null) {
                outputQuery = handle.getConnection().prepareStatement(
                    "SELECT output FROM runs WHERE id = ? AND output IS NOT NULL"
                );
            }
            return outputQuery;
        }

        private PreparedStatement intermediateOutputsQuery() throws SQLException {
            if (intermediateOutputsQuery == null) {
                intermediateOutputsQuery = handle.getConnection().prepareStatement(
                    "SELECT value FROM intermediate_outputs WHERE run_id = ? ORDER BY position"
                );
            }
            return intermediateOutputsQuery;
        }

        @Override
        public void close() {
            try {
                closeQuietly(outputQuery);
                closeQuietly(intermediateOutputsQuery);
            } finally {
                handle.close();
            }
        }

        private static void closeQuietly(PreparedStatement statement) {
            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException failure) {
                    logger.log(Level.WARNING, "Cannot close historical query statement", failure);
                }
            }
        }
    }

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

        synchronized (readerLock) {
            readersOpen = true;
        }
        synchronized (writeLifecycleLock) {
            closing = false;
            writerFailure = null;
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

        List<Reader> readers;
        synchronized (readerLock) {
            readersOpen = false;
            readers = List.copyOf(idleReaders);
            idleReaders.clear();
        }
        for (Reader reader : readers) {
            try {
                reader.close();
            } catch (RuntimeException failure) {
                logger.log(Level.WARNING, "Cannot close historical reader", failure);
            }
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

    private Reader acquireReader() {
        synchronized (readerLock) {
            if (!readersOpen) {
                throw new IllegalStateException("Database is closed");
            }
            Reader reader = idleReaders.pollFirst();
            if (reader != null) {
                return reader;
            }
        }
        return new Reader(jdbi.open());
    }

    private void releaseReader(Reader reader) {
        synchronized (readerLock) {
            if (readersOpen && idleReaders.size() < MAX_IDLE_READERS) {
                idleReaders.addFirst(reader);
                return;
            }
        }
        reader.close();
    }

    private <T> T withReadHandle(Function<Handle, T> work) {
        Reader reader = acquireReader();
        boolean failed = false;
        try {
            return work.apply(reader.handle);
        } catch (Throwable failure) {
            failed = true;
            throw failure;
        } finally {
            if (failed || reader.handle.isClosed()) {
                reader.close();
            } else {
                releaseReader(reader);
            }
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
            // Close admission before draining futures. A concurrent submit can either enter the
            // queued drain or be rejected with the same failure, never be left waiting.
            synchronized (writeLifecycleLock) {
                closing = true;
                writerFailure = fatal;
            }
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
            logger.log(Level.SEVERE, "Database write failed", fatal);
        } finally {
            recordingStatements.clear(); // the writer Handle owns and closes its JDBC connection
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
        var input = run.getRecordedInput();
        var startedAt = run.getStartedAt();

        return submit(handle -> {
            String json = encodeOrNull(input, "input", id);
            executeRecording(handle, """
                INSERT INTO runs (id, caller_id, operation_class, input, started_at)
                VALUES (?, ?, ?, ?, ?)
                """, id.toString(), callerId, className, json, startedAt.toString());
            requireEncoded(json, "input");
        });
    }

    CompletableFuture<Void> recordIntermediateOutput(UUID id, int position, Object output) {
        return submit(handle -> {
            String json = encodeOrNull(output, "intermediate output", id);
            executeRecording(handle, """
                INSERT INTO intermediate_outputs (run_id, position, value)
                VALUES (?, ?, ?)
                """, id.toString(), position, json);
            requireEncoded(json, "intermediate output");
        });
    }

    CompletableFuture<Void> finishRun(Run run) {
        var id = run.getId();
        var output = run.getRecordedOutput();
        var finishedAt = run.getFinishedAt();
        var exception = run.getException();

        return submit(handle -> {
            String json = exception == null ? encodeOrNull(output, "output", id) : null;
            String failure = exception == null ? null : exception.toString();
            executeRecording(handle, """
                UPDATE runs SET output = ?, finished_at = ?, exception = ? WHERE id = ?
                """, json, finishedAt.toString(), failure, id.toString());
            if (exception == null) {
                requireEncoded(json, "output");
            }
        });
    }

    private void executeRecording(Handle handle, String sql, Object... values) {
        try {
            PreparedStatement statement = recordingStatements.get(sql);
            if (statement == null) {
                statement = handle.getConnection().prepareStatement(sql);
                recordingStatements.put(sql, statement);
            }
            for (int i = 0; i < values.length; i++) {
                statement.setObject(i + 1, values[i]);
            }
            if (statement.executeUpdate() != 1) {
                throw new IllegalStateException("Run recording did not affect its expected row");
            }
        } catch (SQLException failure) {
            throw new IllegalStateException("Cannot record Run", failure);
        }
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

    private void requireEncoded(String json, String field) {
        if (json == null) {
            throw new IllegalStateException("Cannot serialize Run " + field);
        }
    }

    CompletableFuture<Void> saveCheckpoint(UUID id, Run.Checkpoint checkpoint) {
        return submit(handle -> executeRecording(handle, """
            UPDATE runs SET checkpoint = ? WHERE id = ?
            """, CHECKPOINT_MAPPER.writeValueAsString(checkpoint), id.toString()));
    }

    /**
     * Detaches the mutable parts of plain Operation contract values. Immutable values are shared;
     * arrays and ordinary Java containers are copied. At the recording boundary a mutable record
     * is represented by its named components, preserving its JSON shape without invoking its
     * constructor. Checkpoints retain their Java types for reconstruction on startup.
     */
    static Object captureValue(Object value) {
        return capture(value, false);
    }

    static Object[] captureCheckpointValues(Object[] values) {
        return (Object[]) capture(values, true);
    }

    private static Object capture(Object value, boolean typed) {
        try {
            return copyValue(value, typed);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalArgumentException("Cannot capture recording value", failure);
        }
    }

    private record RecordAccess(RecordComponent[] components, Method[] accessors, boolean scalar) {}

    private static final ClassValue<RecordAccess> RECORD_ACCESS = new ClassValue<>() {
        @Override
        protected RecordAccess computeValue(Class<?> type) {
            RecordComponent[] components = type.getRecordComponents();
            Method[] accessors = Arrays.stream(components).map(RecordComponent::getAccessor).toArray(Method[]::new);
            for (Method accessor : accessors) {
                accessor.setAccessible(true);
            }
            boolean scalar = Arrays.stream(components)
                .allMatch(component -> isScalarType(component.getType()));
            return new RecordAccess(components, accessors, scalar);
        }
    };

    private static boolean isScalarType(Class<?> type) {
        return type.isPrimitive() || type.isEnum()
            || type == String.class || type == Integer.class || type == Long.class
            || type == Double.class || type == Float.class || type == Boolean.class
            || type == Byte.class || type == Short.class || type == Character.class
            || type == UUID.class || type == BigDecimal.class || type == BigInteger.class
            || type == java.net.URI.class || type == java.net.URL.class
            || type == java.io.File.class || type == java.util.Locale.class
            || type == java.util.Currency.class || type == java.util.regex.Pattern.class;
    }

    private static final Set<Class<?>> IMMUTABLE_CONTAINERS = Set.copyOf(Arrays.asList(
        List.of().getClass(),
        List.of(1).getClass(),
        List.of(1, 2).getClass(),
        List.of(1, 2, 3).getClass(),
        Set.of().getClass(),
        Set.of(1).getClass(),
        Set.of(1, 2).getClass(),
        Set.of(1, 2, 3).getClass(),
        Map.of().getClass(),
        Map.of(1, 2).getClass(),
        Map.of(1, 2, 3, 4).getClass(),
        java.util.Collections.emptyList().getClass(),
        java.util.Collections.emptySet().getClass(),
        java.util.Collections.emptyMap().getClass(),
        java.util.Collections.singletonList(1).getClass(),
        java.util.Collections.singleton(1).getClass(),
        java.util.Collections.singletonMap(1, 2).getClass()
    ));

    @SuppressWarnings("unchecked")
    private static Collection<Object> newMutableCollection(Collection<?> collection, boolean typed) {
        if (typed && collection instanceof SortedSet<?> sorted) {
            return new TreeSet<>((java.util.Comparator<Object>) sorted.comparator());
        }
        if (typed && collection instanceof Set<?>) {
            return LinkedHashSet.newLinkedHashSet(collection.size());
        }
        return new ArrayList<>(collection.size());
    }

    @SuppressWarnings("unchecked")
    private static Object copyValue(Object value, boolean typed) throws ReflectiveOperationException {
        if (value == null || isScalarType(value.getClass()) || value instanceof Enum<?>
                || value instanceof Path || value instanceof TemporalAccessor || value instanceof TemporalAmount) {
            return value;
        }
        if (value instanceof java.util.Optional<?> optional) {
            if (optional.isEmpty()) return optional;
            Object inner = optional.get();
            Object copied = copyValue(inner, typed);
            return copied == inner ? optional : java.util.Optional.of(copied);
        }

        Class<?> type = value.getClass();
        if (type.isArray()) {
            int length = Array.getLength(value);
            Class<?> component = type.getComponentType();
            Object result = Array.newInstance(typed || component.isPrimitive() ? component : Object.class, length);
            if (component.isPrimitive()) {
                System.arraycopy(value, 0, result, 0, length);
            } else {
                for (int i = 0; i < length; i++) {
                    Array.set(result, i, copyValue(Array.get(value, i), typed));
                }
            }
            return result;
        }
        if (value instanceof Map<?, ?> map) {
            boolean immutable = IMMUTABLE_CONTAINERS.contains(type);
            Map<Object, Object> result = immutable ? null : (
                typed && map instanceof SortedMap<?, ?> sorted
                    ? new TreeMap<>((java.util.Comparator<Object>) sorted.comparator())
                    : LinkedHashMap.newLinkedHashMap(map.size())
            );
            int index = 0;
            for (var entry : map.entrySet()) {
                // Ordinary Map keys are stable while present in the Map. Preserve their type and
                // key encoding, including scalar and immutable record keys.
                Object original = entry.getValue();
                Object copied = copyValue(original, typed);
                if (result == null && copied != original) {
                    result = LinkedHashMap.newLinkedHashMap(map.size());
                    int replay = 0;
                    for (var prev : map.entrySet()) {
                        if (replay++ == index) break;
                        result.put(prev.getKey(), prev.getValue());
                    }
                }
                if (result != null) result.put(entry.getKey(), copied);
                index++;
            }
            return result != null ? result : map;
        }
        if (value instanceof Collection<?> collection) {
            boolean immutable = IMMUTABLE_CONTAINERS.contains(type);
            Collection<Object> result = immutable ? null : newMutableCollection(collection, typed);
            int index = 0;
            for (Object element : collection) {
                Object copied = copyValue(element, typed);
                if (result == null && copied != element) {
                    result = newMutableCollection(collection, typed);
                    int replay = 0;
                    for (Object prev : collection) {
                        if (replay++ == index) break;
                        result.add(prev);
                    }
                }
                if (result != null) result.add(copied);
                index++;
            }
            return result != null ? result : collection;
        }
        if (value instanceof Date date) {
            return date.clone();
        }
        if (value instanceof JsonNode node) {
            return node.deepCopy();
        }
        if (type.isRecord()) {
            RecordAccess access = RECORD_ACCESS.get(type);
            if (access.scalar()) {
                return value;
            }
            Object[] arguments = new Object[access.accessors().length];
            boolean changed = false;
            for (int i = 0; i < arguments.length; i++) {
                Object original = access.accessors()[i].invoke(value);
                arguments[i] = copyValue(original, typed);
                changed |= original != arguments[i];
            }
            if (!changed) {
                return value;
            }
            if (!typed) {
                var fields = new LinkedHashMap<String, Object>();
                for (int i = 0; i < arguments.length; i++) {
                    fields.put(access.components()[i].getName(), arguments[i]);
                }
                return fields;
            }
            Class<?>[] types = Arrays.stream(access.components())
                .map(RecordComponent::getType).toArray(Class<?>[]::new);
            boolean assignable = true;
            for (int i = 0; i < types.length; i++) {
                if (arguments[i] != null && !types[i].isPrimitive() && !types[i].isInstance(arguments[i])) {
                    assignable = false;
                    break;
                }
            }
            if (!assignable) {
                return CHECKPOINT_MAPPER.treeToValue(CHECKPOINT_MAPPER.valueToTree(value), type);
            }
            Constructor<?> constructor = type.getDeclaredConstructor(types);
            constructor.setAccessible(true);
            return constructor.newInstance(arguments);
        }
        if (!typed) {
            return MAPPER.valueToTree(value);
        }
        return CHECKPOINT_MAPPER.treeToValue(CHECKPOINT_MAPPER.valueToTree(value), type);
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
        return withReadHandle(handle -> handle
            .createQuery("SELECT * FROM routines WHERE class_name = :name")
            .bind("name", className)
            .mapTo(RoutineSource.class)
            .findOne()
            .orElse(null));
    }

    /** Returns all saved Routine sources ordered by class name. */
    public List<RoutineSource> getRoutines() {
        return withReadHandle(handle -> handle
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
        if (id == null) {
            return null;
        }
        String json;
        Reader reader = acquireReader();
        boolean broken = false;
        try {
            PreparedStatement query = reader.outputQuery();
            query.setString(1, id.toString());
            try (var rows = query.executeQuery()) {
                json = rows.next() ? rows.getString(1) : null;
            }
        } catch (SQLException failure) {
            broken = true;
            throw new IllegalStateException("Cannot read Run output " + id, failure);
        } finally {
            if (broken) {
                reader.close();
            } else {
                releaseReader(reader);
            }
        }

        if (json == null) {
            return null;
        }

        return MAPPER.readValue(json, type);
    }

    /** Reads recorded intermediate outputs for a Run in publication order. */
    public <O> List<O> getIntermediateOutputs(UUID id, Class<O> type) {
        if (id == null) {
            return List.of();
        }
        var raw = new ArrayList<String>();
        Reader reader = acquireReader();
        boolean broken = false;
        try {
            PreparedStatement query = reader.intermediateOutputsQuery();
            query.setString(1, id.toString());
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    raw.add(rows.getString(1));
                }
            }
        } catch (SQLException failure) {
            broken = true;
            throw new IllegalStateException("Cannot read intermediate outputs for " + id, failure);
        } finally {
            if (broken) {
                reader.close();
            } else {
                releaseReader(reader);
            }
        }
        if (raw.isEmpty()) {
            return List.of();
        }
        var result = new ArrayList<O>(raw.size());
        for (String json : raw) {
            result.add(json == null ? null : MAPPER.readValue(json, type));
        }
        return List.copyOf(result);
    }

    /** Submits an ordered write task to the persistent single-writer thread. */
    CompletableFuture<Void> submit(Consumer<Handle> work) {
        var future = new CompletableFuture<Void>();
        var task = new WriteTask(work, future);

        synchronized (writeLifecycleLock) {
            if (closing || writeQueue == null) {
                var rejected = writerFailure == null
                    ? new RejectedExecutionException("Database is closed")
                    : new RejectedExecutionException("Database writer has failed", writerFailure);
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
        return withReadHandle(handle -> handle
            .createQuery(RUN_SELECT + " WHERE runs.id = :id")
            .bind("id", id.toString())
            .mapTo(RunDTO.class)
            .findOne()
            .orElse(null));
    }

    /** Returns unfinished Runs that saved a checkpoint, used once at Core startup for recovery. */
    public List<RunDTO> getInterruptedRunsWithCheckpoint() {
        return withReadHandle(handle -> handle
            .createQuery(RUN_SELECT + """
                WHERE runs.finished_at IS NULL
                  AND runs.checkpoint IS NOT NULL
                """)
            .mapTo(RunDTO.class)
            .list());
    }

    /** Returns lightweight summaries for all recorded Runs without decoding JSON payloads, newest first. */
    public List<RunSummary> getRunSummaries() {
        return withReadHandle(handle -> handle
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
        return withReadHandle(handle -> handle
            .createQuery("""
                SELECT id, trigger_class, name, operation_class, input, config, enabled
                FROM triggers
                ORDER BY name, id
                """)
            .map((rs, ctx) -> mapTriggerRow(rs))
            .list());
    }

    TriggerRow getTriggerRow(UUID id) {
        if (id == null) return null;
        return withReadHandle(handle -> handle.createQuery("""
            SELECT id, trigger_class, name, operation_class, input, config, enabled
            FROM triggers WHERE id = :id
            """)
            .bind("id", id.toString())
            .map((rs, ctx) -> mapTriggerRow(rs))
            .findOne().orElse(null));
    }

    private static TriggerRow mapTriggerRow(java.sql.ResultSet row) throws SQLException {
        return new TriggerRow(
            UUID.fromString(row.getString("id")),
            row.getString("trigger_class"),
            row.getString("name"),
            row.getString("operation_class"),
            row.getString("input"),
            row.getString("config"),
            row.getInt("enabled") != 0
        );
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
        return withReadHandle(handle -> handle
            .createQuery("SELECT name, description FROM declared_events ORDER BY name")
            .mapTo(DeclaredEvent.class)
            .list());
    }
}
