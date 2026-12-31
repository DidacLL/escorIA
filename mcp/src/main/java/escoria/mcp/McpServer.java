package escoria.mcp;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.CompilationResult;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import escoria.protocol.TriggerDTO;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Thin stdio JSON-RPC 2.0 MCP server wrapping {@link CoreGateway} ({@code local-protocol}).
 *
 * <p>Exposes Core discovery, execution, inspection, Triggers, Events, notifications, logs,
 * owner configuration files, and Routine authoring directly so AI clients can configure escorIA
 * or run experiments against the live resident Core without adding domain logic to the server.
 */
public final class McpServer {

    static final String SERVER_NAME = "escoria-mcp";
    static final String SERVER_VERSION = "0.1.0";
    static final String DEFAULT_PROTOCOL_VERSION = "2024-11-05";
    static final ObjectMapper MAPPER = JsonMapper.builder().build();

    private final CoreGateway gateway;

    public McpServer(CoreGateway gateway) {
        this.gateway = Objects.requireNonNull(gateway, "gateway");
    }

    public static void main(String[] args) throws Exception {
        Path root = parseRootArg(args);
        try (var gateway = new CoreGateway.Live(root)) {
            new McpServer(gateway).serve(System.in, System.out);
        }
    }

    private static Path parseRootArg(String[] args) {
        if (args != null) {
            for (int i = 0; i < args.length; i++) {
                if (ApplicationPaths.ROOT_ARGUMENT.equals(args[i]) && i + 1 < args.length) {
                    return Path.of(args[i + 1]);
                }
            }
        }
        return ApplicationPaths.ROOT;
    }

    /** Reads newline-delimited JSON-RPC requests from {@code in} and writes responses to {@code out}. */
    public void serve(InputStream in, OutputStream out) throws IOException {
        var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        var writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));

        String line;
        while ((line = reader.readLine()) != null) {
            if (line.isBlank()) {
                continue;
            }
            ObjectNode response = handleLine(line);
            if (response != null) {
                writer.write(MAPPER.writeValueAsString(response));
                writer.newLine();
                writer.flush();
            }
        }
    }

    /** Handles a single JSON-RPC request line, returning {@code null} for notifications. */
    public ObjectNode handleLine(String rawJson) {
        if (rawJson != null && !rawJson.isEmpty() && rawJson.charAt(0) == '\uFEFF') {
            rawJson = rawJson.substring(1);
        }
        JsonNode message;
        try {
            message = MAPPER.readTree(rawJson);
        } catch (Exception parseError) {
            return jsonRpcError(null, -32700, "Parse error: " + parseError.getMessage());
        }

        if (!message.isObject()) {
            return jsonRpcError(null, -32600, "Invalid Request");
        }

        JsonNode id = message.get("id");
        JsonNode methodNode = message.get("method");
        JsonNode params = message.get("params");
        if (!"2.0".equals(message.path("jsonrpc").asText())
                || methodNode == null || !methodNode.isString() || methodNode.asString().isBlank()) {
            return jsonRpcError(id, -32600, "Invalid Request");
        }
        String method = methodNode.asString();

        // JSON-RPC notifications carry no id and must not receive a response.
        if (id == null || id.isNull()) {
            return null;
        }

        try {
            return switch (method) {
                case "initialize" -> jsonRpcResult(id, buildInitializeResult(params));
                case "ping" -> jsonRpcResult(id, MAPPER.createObjectNode());
                case "tools/list" -> jsonRpcResult(id, buildToolsList());
                case "tools/call" -> jsonRpcResult(id, handleToolCall(params));
                default -> jsonRpcError(id, -32601, "Method not found: " + method);
            };
        } catch (IllegalArgumentException badParams) {
            return jsonRpcError(id, -32602, badParams.getMessage());
        } catch (Exception unexpected) {
            return jsonRpcError(id, -32603, unexpected.getMessage() == null
                ? unexpected.getClass().getSimpleName()
                : unexpected.getMessage());
        }
    }

    private ObjectNode buildInitializeResult(JsonNode params) {
        String requested = params != null ? textOrNull(params, "protocolVersion") : null;
        ObjectNode result = MAPPER.createObjectNode();
        result.put("protocolVersion", List.of("2024-11-05", "2025-03-26").contains(requested == null ? "" : requested)
            ? requested : DEFAULT_PROTOCOL_VERSION);

        ObjectNode capabilities = MAPPER.createObjectNode();
        capabilities.set("tools", MAPPER.createObjectNode());
        result.set("capabilities", capabilities);

        ObjectNode info = MAPPER.createObjectNode();
        info.put("name", SERVER_NAME);
        info.put("version", SERVER_VERSION);
        result.set("serverInfo", info);
        return result;
    }

    private ObjectNode buildToolsList() {
        ObjectNode result = MAPPER.createObjectNode();
        ArrayNode tools = MAPPER.createArrayNode();

        tools.add(tool("ping", "Check whether the resident escorIA Core is reachable.", emptySchema()));
        tools.add(tool(
            "get_operations",
            "List all Operations and compiled Routines discovered by the running escorIA Core, including input/output TypeDTO schemas and families.",
            emptySchema()
        ));
        tools.add(tool(
            "get_families",
            "List all Family interfaces discovered by the running escorIA Core.",
            emptySchema()
        ));
        tools.add(tool(
            "get_system_resources",
            "Read installed and currently available CPU, RAM, and GPU resources reported by Core.",
            emptySchema()
        ));

        ObjectNode runProps = MAPPER.createObjectNode();
        runProps.set("operationClass", prop("string", "Fully qualified class name of the Operation or Routine."));
        runProps.set("input", prop(null, "JSON input matching the Operation's concrete inputType (omit or null for Void)."));
        runProps.set("callerId", prop("string", "Optional caller identifier recorded on the Run (defaults to 'mcp')."));
        runProps.set("await", prop("boolean", "When true, poll getRun until finishedAt is set or timeoutMs expires."));
        runProps.set("timeoutMs", prop("integer", "Maximum milliseconds to wait when await=true (default 60000)."));
        tools.add(tool(
            "run_operation",
            "Start an Operation or Routine in the resident Core. Returns the Run UUID, or the full RunDTO when await=true.",
            schema(runProps, List.of("operationClass"))
        ));

        ObjectNode idSchema = singleIdSchema("Run UUID.");
        tools.add(tool(
            "get_run",
            "Fetch full recorded RunDTO (input, intermediateOutputs, output, timestamps, exception) by UUID.",
            idSchema
        ));

        ObjectNode listRunsProps = MAPPER.createObjectNode();
        listRunsProps.set("sessionOnly", prop("boolean", "If true, return only current-session Runs in memory (default false)."));
        listRunsProps.set("activeOnly", prop("boolean", "If true, return only currently active Runs in Core (default false)."));
        listRunsProps.set("callerId", prop("string", "Optional exact callerId filter."));
        listRunsProps.set("limit", prop("integer", "Optional maximum number of most-recent summaries to return."));
        tools.add(tool(
            "get_run_summaries",
            "List lightweight Run summaries from Core (history, current session, or currently active).",
            schema(listRunsProps, List.of())
        ));

        tools.add(tool(
            "stop_run",
            "Request interruption of a single active Run in Core without affecting unrelated Runs.",
            singleIdSchema("Active Run UUID to interrupt.")
        ));

        tools.add(tool(
            "get_routines",
            "List all saved owner-authored RoutineSource definitions in Core's database.",
            emptySchema()
        ));

        ObjectNode routineSchema = routineSourceSchema();
        tools.add(tool(
            "save_routine",
            "Save an editable RoutineSource in Core's database without compiling it.",
            routineSchema
        ));
        tools.add(tool(
            "compile_routine",
            "Save and compile a RoutineSource in Core, returning CompilationResult diagnostics. Newly compiled Routines are discovered on next Core restart.",
            routineSchema
        ));

        ObjectNode deleteProps = MAPPER.createObjectNode();
        deleteProps.set("className", prop("string", "Class name of the saved Routine to delete."));
        tools.add(tool(
            "delete_routine",
            "Delete a saved Routine from Core's database.",
            schema(deleteProps, List.of("className"))
        ));

        tools.add(tool(
            "get_notifications",
            "List pending owner notifications and unanswered questions currently queued in Core.",
            emptySchema()
        ));

        ObjectNode respondProps = MAPPER.createObjectNode();
        respondProps.set("id", prop("string", "Notification UUID."));
        respondProps.set("answer", prop("string", "Answer string, or null/omitted to dismiss."));
        tools.add(tool(
            "respond_notification",
            "Send an owner answer (or dismiss with null) for a pending Core notification.",
            schema(respondProps, List.of("id"))
        ));

        tools.add(tool(
            "get_trigger_types",
            "List all Trigger types discovered by the running escorIA Core.",
            emptySchema()
        ));
        tools.add(tool(
            "get_triggers",
            "List all configured Triggers persisted in Core.",
            emptySchema()
        ));

        ObjectNode createTriggerProps = MAPPER.createObjectNode();
        createTriggerProps.set("triggerClass", prop("string", "Fully qualified Trigger class name."));
        createTriggerProps.set("name", prop("string", "Human-readable Trigger name."));
        createTriggerProps.set("operationClass", prop("string", "Fully qualified Operation or Routine class name to launch."));
        createTriggerProps.set("input", prop(null, "Optional static JSON input for the bound Operation."));
        createTriggerProps.set("config", prop(null, "Optional JSON configuration matching the Trigger type's config schema."));
        createTriggerProps.set("enabled", prop("boolean", "Whether to enable the Trigger immediately (default true)."));
        tools.add(tool(
            "create_trigger",
            "Create and persist a new Trigger bound to an Operation in Core.",
            schema(createTriggerProps, List.of("triggerClass", "name", "operationClass"))
        ));

        ObjectNode updateTriggerProps = MAPPER.createObjectNode();
        updateTriggerProps.set("id", prop("string", "Existing Trigger UUID."));
        updateTriggerProps.set("name", prop("string", "Updated human-readable Trigger name."));
        updateTriggerProps.set("operationClass", prop("string", "Updated bound Operation or Routine class name."));
        updateTriggerProps.set("input", prop(null, "Updated static JSON input."));
        updateTriggerProps.set("config", prop(null, "Updated Trigger configuration JSON."));
        updateTriggerProps.set("enabled", prop("boolean", "Whether the Trigger should be enabled."));
        tools.add(tool(
            "update_trigger",
            "Update an existing persisted Trigger's binding, input, configuration, and enabled state.",
            schema(updateTriggerProps, List.of("id", "name", "operationClass", "enabled"))
        ));

        ObjectNode enableTriggerProps = MAPPER.createObjectNode();
        enableTriggerProps.set("id", prop("string", "Trigger UUID."));
        enableTriggerProps.set("enabled", prop("boolean", "Desired enabled state."));
        tools.add(tool(
            "set_trigger_enabled",
            "Enable or disable a persisted Trigger live without restarting Core.",
            schema(enableTriggerProps, List.of("id", "enabled"))
        ));

        tools.add(tool(
            "delete_trigger",
            "Delete a Trigger from Core and SQLite, stopping any active listener for it.",
            singleIdSchema("Trigger UUID to delete.")
        ));

        tools.add(tool(
            "get_declared_events",
            "List all declared named events ordered by name.",
            emptySchema()
        ));

        ObjectNode declareEventProps = MAPPER.createObjectNode();
        declareEventProps.set("name", prop("string", "Named event identifier."));
        declareEventProps.set("description", prop("string", "Optional human-readable event description."));
        tools.add(tool(
            "declare_event",
            "Declare or update a named event for discovery and EventTrigger binding.",
            schema(declareEventProps, List.of("name"))
        ));

        ObjectNode emitEventProps = MAPPER.createObjectNode();
        emitEventProps.set("eventName", prop("string", "Name of the event to emit."));
        emitEventProps.set("payload", prop(null, "Optional JSON payload delivered to matching EventTriggers."));
        tools.add(tool(
            "emit_event",
            "Emit a named event into Core and return the UUIDs of any Runs started by matching EventTriggers.",
            schema(emitEventProps, List.of("eventName"))
        ));

        ObjectNode fireTriggerProps = MAPPER.createObjectNode();
        fireTriggerProps.set("id", prop("string", "Enabled Trigger UUID to activate."));
        fireTriggerProps.set("payload", prop(null, "Optional JSON event payload."));
        tools.add(tool(
            "fire_trigger",
            "Activate a specific enabled Trigger by ID with optional payload, returning the started Run UUID or null.",
            schema(fireTriggerProps, List.of("id"))
        ));

        ObjectNode logProps = MAPPER.createObjectNode();
        logProps.set("maxLines", prop("integer", "Maximum trailing log lines to return (default 200, max 2000)."));
        tools.add(tool(
            "read_logs",
            "Read the most recent lines from Core's local log file.",
            schema(logProps, List.of())
        ));

        tools.add(tool(
            "list_config_files",
            "List owner-editable configuration files under the target escorIA root's configuration/ directory.",
            emptySchema()
        ));

        ObjectNode configReadProps = MAPPER.createObjectNode();
        configReadProps.set("name", prop("string", "Relative path inside configuration/ (e.g. 'escoria.properties')."));
        tools.add(tool(
            "read_config_file",
            "Read an owner-editable UTF-8 configuration file inside configuration/.",
            schema(configReadProps, List.of("name"))
        ));

        ObjectNode configWriteProps = MAPPER.createObjectNode();
        configWriteProps.set("name", prop("string", "Relative path inside configuration/ (e.g. 'escoria.properties')."));
        configWriteProps.set("content", prop("string", "Full UTF-8 text content to write atomically."));
        tools.add(tool(
            "write_config_file",
            "Atomically write an owner-editable UTF-8 configuration file inside configuration/.",
            schema(configWriteProps, List.of("name", "content"))
        ));

        tools.add(tool(
            "stop_core",
            "Request orderly shutdown of the resident Core process and return its PID.",
            emptySchema()
        ));

        result.set("tools", tools);
        return result;
    }

    private ObjectNode handleToolCall(JsonNode params) {
        if (params == null || !params.isObject()) {
            throw new IllegalArgumentException("Missing tools/call params");
        }
        String name = textOrNull(params, "name");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Missing tool name");
        }
        JsonNode args = params.get("arguments");
        if (args == null || args.isNull()) {
            args = MAPPER.createObjectNode();
        }
        if (!args.isObject()) {
            throw new IllegalArgumentException("Tool arguments must be an object");
        }

        try {
            if (!gateway.isMcpEnabled()) {
                ObjectNode err = MAPPER.createObjectNode();
                err.put("error",
                    "MCP access is disabled in escoria.properties. Set "
                        + CoreGateway.MCP_ENABLED_KEY
                        + "=true in escorIA Configuration to enable MCP connections.");
                return toolResult(err, true);
            }
            Object payload = dispatchTool(name, args);
            boolean failed = "run_operation".equals(name) && payload instanceof RunDTO run
                && (run.finishedAt() == null || run.exception() != null);
            if ("compile_routine".equals(name) && payload instanceof JsonNode compilation) {
                failed = !compilation.path("successful").asBoolean();
            }
            return toolResult(payload, failed);
        } catch (Exception failure) {
            ObjectNode err = MAPPER.createObjectNode();
            err.put("error", failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
            return toolResult(err, true);
        }
    }

    private Object dispatchTool(String name, JsonNode args) throws IOException {
        return switch (name) {
            case "ping" -> {
                ObjectNode out = MAPPER.createObjectNode();
                out.put("ok", gateway.ping());
                yield out;
            }
            case "get_operations" -> gateway.getOperations();
            case "get_families" -> gateway.getFamilies();
            case "get_system_resources" -> gateway.getSystemResources();
            case "run_operation" -> executeRun(args);
            case "get_run" -> gateway.getRun(parseUuid(requireText(args, "id")));
            case "get_run_summaries" -> listRunSummaries(args);
            case "stop_run" -> {
                UUID id = parseUuid(requireText(args, "id"));
                boolean stopped = gateway.stopRun(id);
                ObjectNode out = MAPPER.createObjectNode();
                out.put("id", id.toString());
                out.put("stopped", stopped);
                yield out;
            }
            case "get_routines" -> gateway.getRoutines();
            case "save_routine" -> {
                RoutineSource source = parseRoutineSource(args);
                gateway.saveRoutine(source);
                ObjectNode ok = MAPPER.createObjectNode();
                ok.put("saved", true);
                ok.put("className", source.className());
                yield ok;
            }
            case "compile_routine" -> {
                RoutineSource source = parseRoutineSource(args);
                CompilationResult compiled = gateway.compileRoutine(source);
                ObjectNode out = MAPPER.valueToTree(compiled);
                if (compiled.successful()) {
                    out.put("note", "Compiled successfully. Restart Core to discover newly compiled Routine classes.");
                }
                yield out;
            }
            case "delete_routine" -> {
                String className = requireText(args, "className");
                gateway.deleteRoutine(className);
                ObjectNode ok = MAPPER.createObjectNode();
                ok.put("deleted", true);
                ok.put("className", className);
                yield ok;
            }
            case "get_notifications" -> gateway.getNotifications();
            case "respond_notification" -> {
                UUID id = parseUuid(requireText(args, "id"));
                String answer = textOrNull(args, "answer");
                gateway.respondNotification(id, answer);
                ObjectNode ok = MAPPER.createObjectNode();
                ok.put("responded", true);
                ok.put("id", id.toString());
                yield ok;
            }
            case "get_trigger_types" -> gateway.getTriggerTypes();
            case "get_triggers" -> gateway.getTriggers();
            case "create_trigger" -> {
                String triggerClass = requireText(args, "triggerClass");
                String triggerName = requireText(args, "name");
                String operationClass = requireText(args, "operationClass");
                Object input = optionalJson(args, "input");
                Object config = optionalJson(args, "config");
                boolean enabled = !args.has("enabled") || requireBoolean(args, "enabled");
                yield gateway.createTrigger(triggerClass, triggerName, operationClass, input, config, enabled);
            }
            case "update_trigger" -> {
                UUID id = parseUuid(requireText(args, "id"));
                String triggerName = requireText(args, "name");
                String operationClass = requireText(args, "operationClass");
                Object input = optionalJson(args, "input");
                Object config = optionalJson(args, "config");
                boolean enabled = requireBoolean(args, "enabled");
                yield gateway.updateTrigger(id, triggerName, operationClass, input, config, enabled);
            }
            case "set_trigger_enabled" -> {
                UUID id = parseUuid(requireText(args, "id"));
                boolean enabled = requireBoolean(args, "enabled");
                TriggerDTO updated = gateway.setTriggerEnabled(id, enabled);
                yield updated;
            }
            case "delete_trigger" -> {
                UUID id = parseUuid(requireText(args, "id"));
                gateway.deleteTrigger(id);
                ObjectNode ok = MAPPER.createObjectNode();
                ok.put("deleted", true);
                ok.put("id", id.toString());
                yield ok;
            }
            case "get_declared_events" -> gateway.getDeclaredEvents();
            case "declare_event" -> {
                String eventName = requireText(args, "name");
                String description = textOrNull(args, "description");
                gateway.declareEvent(eventName, description);
                ObjectNode ok = MAPPER.createObjectNode();
                ok.put("declared", true);
                ok.put("name", eventName);
                yield ok;
            }
            case "emit_event" -> {
                String eventName = requireText(args, "eventName");
                Object payload = optionalJson(args, "payload");
                List<UUID> runIds = gateway.emitEvent(eventName, payload);
                ObjectNode out = MAPPER.createObjectNode();
                out.put("eventName", eventName);
                ArrayNode ids = MAPPER.createArrayNode();
                for (UUID runId : runIds) {
                    ids.add(runId.toString());
                }
                out.set("runIds", ids);
                yield out;
            }
            case "fire_trigger" -> {
                UUID id = parseUuid(requireText(args, "id"));
                Object payload = optionalJson(args, "payload");
                UUID runId = gateway.fireTrigger(id, payload);
                ObjectNode out = MAPPER.createObjectNode();
                out.put("triggerId", id.toString());
                if (runId == null) {
                    out.putNull("runId");
                } else {
                    out.put("runId", runId.toString());
                }
                yield out;
            }
            case "read_logs" -> {
                int maxLines = args.has("maxLines") && args.get("maxLines").isInt()
                    ? args.get("maxLines").asInt()
                    : 200;
                ObjectNode out = MAPPER.createObjectNode();
                out.put("logs", gateway.readRecentLogs(maxLines));
                yield out;
            }
            case "list_config_files" -> gateway.listConfigFiles();
            case "read_config_file" -> {
                String fileName = requireText(args, "name");
                ObjectNode out = MAPPER.createObjectNode();
                out.put("name", fileName);
                out.put("content", gateway.readConfigFile(fileName));
                yield out;
            }
            case "write_config_file" -> {
                String fileName = requireText(args, "name");
                if (!args.has("content") || !args.get("content").isString()) {
                    throw new IllegalArgumentException("Expected text argument: content");
                }
                String content = args.get("content").asString();
                gateway.writeConfigFile(fileName, content);
                ObjectNode out = MAPPER.createObjectNode();
                out.put("written", true);
                out.put("name", fileName);
                yield out;
            }
            case "stop_core" -> {
                long pid = gateway.stopCore();
                ObjectNode out = MAPPER.createObjectNode();
                out.put("stoppingPid", pid);
                yield out;
            }
            default -> throw new IllegalArgumentException("Unknown tool: " + name);
        };
    }

    private Object executeRun(JsonNode args) throws IOException {
        String operationClass = requireText(args, "operationClass");
        Object input = optionalJson(args, "input");
        String callerId = textOrNull(args, "callerId");
        if (callerId == null || callerId.isBlank()) {
            callerId = "mcp";
        }
        boolean await = args.has("await") && requireBoolean(args, "await");
        long timeoutMs = 60_000L;
        if (args.has("timeoutMs")) {
            JsonNode timeout = args.get("timeoutMs");
            if (!timeout.isIntegralNumber() || !timeout.canConvertToLong() || timeout.asLong() <= 0) {
                throw new IllegalArgumentException("timeoutMs must be a positive integer.");
            }
            timeoutMs = timeout.asLong();
        }

        UUID runId = gateway.run(operationClass, input, callerId);
        if (!await) {
            ObjectNode out = MAPPER.createObjectNode();
            out.put("runId", runId.toString());
            out.put("callerId", callerId);
            return out;
        }
        return awaitRun(gateway, runId, timeoutMs);
    }

    static RunDTO awaitRun(CoreGateway gateway, UUID runId, long timeoutMs) throws IOException {
        long duration = java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(Math.max(100L, timeoutMs));
        long started = System.nanoTime();
        RunDTO latest = gateway.getRun(runId);
        while ((latest == null || latest.finishedAt() == null) && System.nanoTime() - started < duration) {
            try {
                Thread.sleep(25L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                break;
            }
            latest = gateway.getRun(runId);
        }
        if (latest == null) throw new IOException("Run " + runId + " has not become visible.");
        return latest;
    }

    private List<RunSummary> listRunSummaries(JsonNode args) throws IOException {
        boolean sessionOnly = args.has("sessionOnly") && args.get("sessionOnly").asBoolean(false);
        boolean activeOnly = args.has("activeOnly") && args.get("activeOnly").asBoolean(false);
        String callerFilter = textOrNull(args, "callerId");
        int limit = args.has("limit") && args.get("limit").isInt() ? args.get("limit").asInt() : -1;
        return filterRunSummaries(gateway, sessionOnly, activeOnly, callerFilter, limit);
    }

    static List<RunSummary> filterRunSummaries(
        CoreGateway gateway,
        boolean sessionOnly,
        boolean activeOnly,
        String callerFilter,
        int limit
    ) throws IOException {
        if (!activeOnly) return gateway.getRunSummaries(sessionOnly, callerFilter, limit);
        List<RunSummary> summaries = gateway.getActiveRunSummaries().stream()
            .sorted(java.util.Comparator.comparing(RunSummary::startedAt,
                java.util.Comparator.nullsFirst(java.util.Comparator.reverseOrder()))).toList();
        if (callerFilter != null && !callerFilter.isBlank()) {
            summaries = summaries.stream()
                .filter(s -> callerFilter.equals(s.callerId()))
                .toList();
        }
        if (limit >= 0 && summaries.size() > limit) {
            return summaries.subList(0, limit);
        }
        return summaries;
    }

    static RoutineSource parseRoutineSource(JsonNode args) {
        String className = requireText(args, "className");
        String title = textOrNull(args, "title");
        String description = textOrNull(args, "description");
        String family = textOrNull(args, "family");
        String inputType = textOrNull(args, "inputType");
        String outputType = textOrNull(args, "outputType");
        boolean resumable = args.has("resumable") && args.get("resumable").asBoolean(false);
        List<String> imports = stringList(args.get("imports"));
        List<String> sharedOps = stringList(args.get("sharedOperations"));
        List<String> inputFields = stringList(args.get("inputFields"));
        String body = textOrNull(args, "body");
        if (body == null) body = "";
        return new RoutineSource(
            className, title, description, family, inputType, outputType,
            resumable, imports, sharedOps, body, inputFields
        );
    }

    private static List<String> stringList(JsonNode node) {
        if (node == null || node.isNull()) return List.of();
        if (!node.isArray()) throw new IllegalArgumentException("Expected an array of strings.");
        List<String> items = new ArrayList<>();
        for (JsonNode element : node) {
            if (!element.isString()) throw new IllegalArgumentException("Expected an array of strings.");
            items.add(element.asString());
        }
        return items;
    }

    private ObjectNode singleIdSchema(String description) {
        ObjectNode props = MAPPER.createObjectNode();
        props.set("id", prop("string", description));
        return schema(props, List.of("id"));
    }

    private ObjectNode routineSourceSchema() {
        ObjectNode props = MAPPER.createObjectNode();
        props.set("className", prop("string", "Fully qualified or simple class name of the Routine."));
        props.set("title", prop("string", "Optional short human-friendly title."));
        props.set("description", prop("string", "Optional human-readable description."));
        props.set("family", prop("string", "Optional Family interface name supplying I/O types."));
        props.set("inputType", prop("string", "Concrete input class name (used when family is empty)."));
        props.set("outputType", prop("string", "Concrete output class name (used when family is empty)."));
        props.set("resumable", prop("boolean", "Whether to generate a ResumableRoutine supporting checkpoint(...)."));
        props.set("imports", arrayProp("string", "Explicit Java class imports."));
        props.set("sharedOperations", arrayProp("string", "Optional shared Operation declarations ('<Type> <name>')."));
        props.set("inputFields", arrayProp("string", "Optional compound input record fields ('<Type> <name>'); generates an inner public record Input when family is empty."));
        props.set("body", prop("string", "Raw Java statements for the execute method body."));
        return schema(props, List.of("className", "body"));
    }

    private ObjectNode tool(String name, String description, ObjectNode inputSchema) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("name", name);
        node.put("description", description);
        node.set("inputSchema", inputSchema);
        return node;
    }

    private ObjectNode emptySchema() {
        return schema(MAPPER.createObjectNode(), List.of());
    }

    private ObjectNode schema(ObjectNode properties, List<String> required) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("type", "object");
        node.set("properties", properties);
        if (!required.isEmpty()) {
            ArrayNode req = MAPPER.createArrayNode();
            required.forEach(req::add);
            node.set("required", req);
        }
        return node;
    }

    private ObjectNode prop(String type, String description) {
        ObjectNode node = MAPPER.createObjectNode();
        if (type != null) {
            node.put("type", type);
        }
        node.put("description", description);
        return node;
    }

    private ObjectNode arrayProp(String itemType, String description) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("type", "array");
        ObjectNode items = MAPPER.createObjectNode();
        items.put("type", itemType);
        node.set("items", items);
        node.put("description", description);
        return node;
    }

    private ObjectNode toolResult(Object payload, boolean isError) {
        ObjectNode result = MAPPER.createObjectNode();
        ArrayNode content = MAPPER.createArrayNode();
        ObjectNode text = MAPPER.createObjectNode();
        text.put("type", "text");
        text.put("text", MAPPER.writeValueAsString(payload));
        content.add(text);
        result.set("content", content);
        result.put("isError", isError);
        return result;
    }

    private ObjectNode jsonRpcResult(JsonNode id, ObjectNode result) {
        ObjectNode response = MAPPER.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id);
        response.set("result", result);
        return response;
    }

    private ObjectNode jsonRpcError(JsonNode id, int code, String message) {
        ObjectNode response = MAPPER.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id == null ? MAPPER.nullNode() : id);
        ObjectNode error = MAPPER.createObjectNode();
        error.put("code", code);
        error.put("message", message);
        response.set("error", error);
        return response;
    }

    static Object optionalJson(JsonNode node, String field) {
        if (node == null || !node.has(field)) {
            return null;
        }
        JsonNode value = node.get(field);
        return (value == null || value.isNull()) ? null : value;
    }

    static boolean requireBoolean(JsonNode node, String field) {
        if (node == null || !node.has(field) || !node.get(field).isBoolean()) {
            throw new IllegalArgumentException("Missing required boolean argument: " + field);
        }
        return node.get(field).asBoolean();
    }

    static String requireText(JsonNode node, String field) {
        String value = textOrNull(node, field);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required argument: " + field);
        }
        return value;
    }

    static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field)) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) return null;
        if (!value.isString()) throw new IllegalArgumentException("Expected text argument: " + field);
        return value.asString();
    }

    static UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException bad) {
            throw new IllegalArgumentException("Invalid UUID: " + raw);
        }
    }
}
