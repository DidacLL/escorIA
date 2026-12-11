package escoria.core;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.CheckedWork;
import escoria.protocol.LocalProtocol;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

final class ExecutionTrace implements AutoCloseable {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final Logger ROOT_LOGGER = Logger.getLogger("");
    private static final SimpleFormatter LOG_FORMAT = new SimpleFormatter();

    record Execution(String id, String operationId, String name, Instant startedAt,
                     AtomicInteger waiting, ConcurrentLinkedQueue<String> recordingProblems) {
        Execution(String operationId, String name) {
            this(UUID.randomUUID().toString(), operationId, name, Instant.now(),
                    new AtomicInteger(), new ConcurrentLinkedQueue<>());
        }
    }

    record Call(Execution execution, String id, String parentId, String operationId, String name) {
        static Call create(Execution execution, Call parent, String operationId, String name) {
            return new Call(execution, UUID.randomUUID().toString(), parent == null ? null : parent.id(),
                    operationId, name);
        }
    }

    private final ConcurrentHashMap<String, Execution> active = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ObjectNode> recordingFailures = new ConcurrentHashMap<>();
    private final ThreadLocal<Execution> submitted = new ThreadLocal<>();
    private final ThreadLocal<Call> current = new ThreadLocal<>();
    private final ExecutionLog log;
    private final Consumer<ObjectNode> events;

    private final Handler routineLogs = new Handler() {
        @Override
        public void publish(LogRecord entry) {
            var call = current.get();
            if (call == null || !isLoggable(entry)) return;
            try {
                var message = callRecord("log", call).put("at", entry.getInstant().toString())
                        .put("logger", entry.getLoggerName()).put("level", entry.getLevel().getName())
                        .put("message", LOG_FORMAT.formatMessage(entry));
                if (entry.getThrown() != null) message.set("exception", describe(entry.getThrown()));
                append(call.execution(), message);
            } catch (RuntimeException | LinkageError | AssertionError | StackOverflowError failure) {
                problem(call.execution(), "Cannot observe the Routine log", failure);
            }
        }

        @Override public void flush() {}
        @Override public void close() {}
    };

    ExecutionTrace(ExecutionLog log, Consumer<ObjectNode> events) {
        this.log = log;
        this.events = events;
        ROOT_LOGGER.addHandler(routineLogs);
    }

    Execution reserve(String operationId, String name) {
        var execution = new Execution(operationId, name);
        active.put(execution.id(), execution);
        return execution;
    }

    void run(Execution execution, CheckedWork<?> invoke) {
        submitted.set(execution);
        changed(execution.id());
        try {
            invoke.run();
        } catch (Exception | Error failure) {
            // The final call boundary has already retained the original failure.
        } finally {
            submitted.remove();
            active.remove(execution.id(), execution);
            changed(execution.id());
        }
    }

    <O> O observe(String operationId, String name, Class<?> inputType, Class<?> outputType,
                  Object input, CheckedWork<O> body) throws Exception {
        var parent = current.get();
        var execution = parent == null ? submitted.get() : parent.execution();
        boolean ownRoot = execution == null;
        if (ownRoot) execution = reserve(operationId, name);
        var call = Call.create(execution, parent, operationId, name);
        var entry = callRecord("entry", call)
                .put("startedAt", (parent == null ? execution.startedAt() : Instant.now()).toString());
        if (inputType != null && outputType != null) {
            entry.put("inputType", inputType.getName()).put("outputType", outputType.getName());
        }
        present(entry, "input", input, execution);
        append(execution, entry);
        current.set(call);

        O result = null;
        Throwable failure = null;
        long start = System.nanoTime();
        try {
            result = body.run();
            return result;
        } catch (Exception | Error thrown) {
            failure = thrown;
            throw thrown;
        } finally {
            long elapsed = System.nanoTime() - start;
            current.remove();
            try {
                finish(call, result, failure, elapsed);
            } finally {
                if (parent != null) current.set(parent);
                if (ownRoot) {
                    active.remove(execution.id(), execution);
                    changed(execution.id());
                }
            }
        }
    }

    private void finish(Call call, Object result, Throwable failure, long elapsed) {
        var execution = call.execution();
        var state = failure == null ? "returned" : "failed";
        var ended = Instant.now().toString();
        var exit = callRecord("exit", call).put("state", state).put("endedAt", ended)
                .put("elapsedNanos", elapsed);
        if (failure == null) present(exit, "result", result, execution);
        else {
            try {
                exit.set("exception", describe(failure));
            } catch (RuntimeException | LinkageError | AssertionError | StackOverflowError problem) {
                problem(execution, "Cannot present exception", problem);
            }
        }
        append(execution, exit);
        if (call.parentId() == null && !execution.recordingProblems().isEmpty()) {
            var summary = summary(execution).put("state", state).put("endedAt", ended);
            addProblems(summary, execution.recordingProblems());
            recordingFailures.put(execution.id(), summary);
        }
    }

    void effect(String description) {
        var call = current.get();
        if (call != null) {
            append(call.execution(), callRecord("effect", call)
                    .put("at", Instant.now().toString()).put("description", description));
        }
    }

    Call current() {
        return current.get();
    }

    void changed(String id) {
        event("execution.changed", JSON.objectNode().put("executionId", id));
    }

    void event(String name, ObjectNode data) {
        try {
            events.accept(LocalProtocol.event(name, data));
        } catch (RuntimeException | LinkageError | AssertionError | StackOverflowError failure) {
            System.err.println("Cannot deliver an escorIA notification: " + failure);
        }
    }

    ObjectNode list() throws IOException {
        var ids = new HashSet<>(active.keySet());
        ids.addAll(log.recordedIds());
        ids.addAll(recordingFailures.keySet());
        var summaries = new ArrayList<ObjectNode>();
        for (String id : ids) {
            var state = read(id, false);
            if (state != null) summaries.add(state.summary());
        }
        summaries.sort(Comparator.comparing((ObjectNode node) -> Instant.parse(node.path("startedAt").asText()))
                .reversed().thenComparing(node -> node.path("executionId").asText()));
        var result = JSON.objectNode();
        result.putArray("executions").addAll(summaries);
        return result;
    }

    ObjectNode inspect(String id) throws IOException {
        if (!ExecutionLog.isId(id)) throw new IllegalArgumentException("Invalid execution ID: " + id);
        var inspection = read(id, true);
        if (inspection == null) throw new IllegalArgumentException("Unknown execution: " + id);
        var result = JSON.objectNode();
        result.set("execution", inspection.summary());
        result.putArray("calls").addAll(inspection.calls());
        return result;
    }

    private record Inspection(ObjectNode summary, List<ObjectNode> calls) {}

    private Inspection read(String id, boolean detail) throws IOException {
        var running = active.get(id);
        var inspection = read(id, running, detail);
        if (running != null && !active.containsKey(id)) {
            // Read the final append if this scan overlapped the end of the invocation.
            inspection = read(id, null, detail);
        }
        return inspection;
    }

    private Inspection read(String id, Execution running, boolean detail) throws IOException {
        var calls = new LinkedHashMap<String, ObjectNode>();
        var root = JSON.objectNode();
        log.scan(id, record -> {
            boolean topLevel = record.path("parentCallId").isNull();
            String type = record.path("type").asText();
            if (topLevel && "entry".equals(type)) {
                for (String key : List.of("executionId", "operationId", "name", "startedAt")) {
                    root.set(key, record.get(key));
                }
                root.put("state", running == null ? "noRecordedEnd" : "running");
            } else if (topLevel && "exit".equals(type) && !root.isEmpty()) {
                root.set("state", record.get("state"));
                root.set("endedAt", record.get("endedAt"));
            }
            if (detail) addCall(calls, record, type, running != null);
        });

        var summary = recordingFailures.get(id);
        if (summary == null && !root.isEmpty()) summary = root;
        if (summary == null && running != null) summary = summary(running).put("state", "running");
        if (summary != null && running != null) {
            summary = summary.deepCopy();
            if ("running".equals(summary.path("state").asText()) && running.waiting().get() > 0) {
                summary.put("state", "waitingForAnswer");
            }
            if (!running.recordingProblems().isEmpty()) addProblems(summary, running.recordingProblems());
        }
        return summary == null ? null : new Inspection(summary, List.copyOf(calls.values()));
    }

    private static void addCall(LinkedHashMap<String, ObjectNode> calls, ObjectNode record, String type,
                                boolean running) {
        var callId = record.path("callId").asText();
        if ("entry".equals(type)) {
            record.remove("type");
            record.put("state", running ? "running" : "noRecordedEnd");
            record.putArray("effects");
            record.putArray("logs");
            calls.put(callId, record);
            return;
        }

        var call = calls.get(callId);
        if (call == null) return;
        switch (type) {
            case "exit" -> {
                for (String key : List.of("state", "endedAt", "elapsedNanos", "result", "resultProblem", "exception")) {
                    if (record.has(key)) call.set(key, record.get(key));
                }
            }
            case "effect", "log" -> {
                record.remove(List.of("type", "executionId", "callId", "parentCallId", "operationId", "name"));
                call.withArray("effect".equals(type) ? "effects" : "logs").add(record);
            }
            default -> { }
        }
    }
    private static ObjectNode summary(Execution execution) {
        return JSON.objectNode().put("executionId", execution.id()).put("operationId", execution.operationId())
                .put("name", execution.name()).put("startedAt", execution.startedAt().toString());
    }

    private static ObjectNode callRecord(String type, Call call) {
        return JSON.objectNode().put("type", type).put("executionId", call.execution().id())
                .put("callId", call.id()).put("parentCallId", call.parentId())
                .put("operationId", call.operationId()).put("name", call.name());
    }

    private static ObjectNode describe(Throwable failure) {
        var trace = new java.io.StringWriter();
        failure.printStackTrace(new java.io.PrintWriter(trace));
        return JSON.objectNode().put("type", failure.getClass().getName())
                .put("message", failure.getMessage()).put("stackTrace", trace.toString());
    }

    private void present(ObjectNode record, String field, Object value, Execution execution) {
        try {
            record.set(field, log.present(value));
        } catch (RuntimeException | LinkageError | AssertionError | StackOverflowError failure) {
            problem(execution, "Cannot present the actual " + field, failure);
            record.put(field + "Problem", "The actual " + field + " could not be recorded");
        }
    }

    private void append(Execution execution, ObjectNode record) {
        try {
            log.append(execution.id(), record);
        } catch (RuntimeException | LinkageError | AssertionError | StackOverflowError failure) {
            problem(execution, "Cannot write the " + record.path("type").asText() + " observation", failure);
        }
    }

    private static void problem(Execution execution, String message, Throwable failure) {
        var detail = message + ": " + failure;
        execution.recordingProblems().add(detail);
        System.err.println("escorIA " + execution.id() + " " + detail);
    }

    private static void addProblems(ObjectNode summary, Iterable<String> problems) {
        var array = summary.putArray("observationProblems");
        problems.forEach(array::add);
    }

    @Override
    public void close() {
        ROOT_LOGGER.removeHandler(routineLogs);
    }
}
