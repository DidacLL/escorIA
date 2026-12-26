package escoria.mcp;

import escoria.protocol.CompilationResult;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;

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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Minimal stdio JSON-RPC 2.0 MCP server wrapping {@code local-protocol}'s {@code CoreClient}.
 *
 * <p>Exposes Core discovery, execution, inspection, notifications, logs, and Routine authoring
 * directly so AI clients can configure escorIA or run experiments against the live resident Core.
 */
public final class McpServer {

    static final String SERVER_NAME = "escoria-mcp";
    static final String SERVER_VERSION = "0.1.0";
    static final String DEFAULT_PROTOCOL_VERSION = "2024-11-05";

    private final CoreGateway gateway;
    private final ObjectMapper mapper = JsonMapper.builder().build();

    public McpServer(CoreGateway gateway) {
        this.gateway = gateway;
    }

    public static void main(String[] args) throws Exception {
        try (var gateway = new CoreGateway.Live()) {
            new McpServer(gateway).serve(System.in, System.out);
        }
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
                writer.write(mapper.writeValueAsString(response));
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
            message = mapper.readTree(rawJson);
        } catch (Exception parseError) {
            return jsonRpcError(null, -32700, "Parse error: " + parseError.getMessage());
        }

        if (!message.isObject()) {
            return jsonRpcError(null, -32600, "Invalid Request");
        }

        JsonNode id = message.get("id");
        String method = textOrNull(message, "method");
        JsonNode params = message.get("params");

        if (method == null || method.isBlank()) {
            return id == null ? null : jsonRpcError(id, -32600, "Missing method");
        }

        // JSON-RPC notifications carry no id and must not receive a response.
        if (id == null || id.isNull()) {
            return null;
        }

        try {
            return switch (method) {
                case "initialize" -> jsonRpcResult(id, buildInitializeResult(params));
                case "ping" -> jsonRpcResult(id, mapper.createObjectNode());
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
        ObjectNode result = mapper.createObjectNode();
        result.put("protocolVersion", requested != null && !requested.isBlank() ? requested : DEFAULT_PROTOCOL_VERSION);

        ObjectNode capabilities = mapper.createObjectNode();
        capabilities.set("tools", mapper.createObjectNode());
        result.set("capabilities", capabilities);

        ObjectNode info = mapper.createObjectNode();
        info.put("name", SERVER_NAME);
        info.put("version", SERVER_VERSION);
        result.set("serverInfo", info);
        return result;
    }

    private ObjectNode buildToolsList() {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode tools = mapper.createArrayNode();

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

        ObjectNode runProps = mapper.createObjectNode();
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

        ObjectNode getRunProps = mapper.createObjectNode();
        getRunProps.set("id", prop("string", "Run UUID."));
        tools.add(tool(
            "get_run",
            "Fetch full recorded RunDTO (input, intermediateOutputs, output, timestamps, exception) by UUID.",
            schema(getRunProps, List.of("id"))
        ));

        ObjectNode listRunsProps = mapper.createObjectNode();
        listRunsProps.set("sessionOnly", prop("boolean", "If true, return only current-session Runs in memory (default false)."));
        listRunsProps.set("callerId", prop("string", "Optional exact callerId filter."));
        listRunsProps.set("limit", prop("integer", "Optional maximum number of most-recent summaries to return."));
        tools.add(tool(
            "get_run_summaries",
            "List lightweight Run summaries from Core (SQLite history overlaid with current session).",
            schema(listRunsProps, List.of())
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

        ObjectNode deleteProps = mapper.createObjectNode();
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

        ObjectNode respondProps = mapper.createObjectNode();
        respondProps.set("id", prop("string", "Notification UUID."));
        respondProps.set("answer", prop("string", "Answer string, or null/omitted to dismiss."));
        tools.add(tool(
            "respond_notification",
            "Send an owner answer (or dismiss with null) for a pending Core notification.",
            schema(respondProps, List.of("id"))
        ));

        ObjectNode logProps = mapper.createObjectNode();
        logProps.set("maxLines", prop("integer", "Maximum trailing log lines to return (default 200, max 2000)."));
        tools.add(tool(
            "read_logs",
            "Read the most recent lines from Core's local log file.",
            schema(logProps, List.of())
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
            args = mapper.createObjectNode();
        }
        if (!args.isObject()) {
            throw new IllegalArgumentException("Tool arguments must be an object");
        }

        try {
            Object payload = dispatchTool(name, args);
            return toolResult(payload, false);
        } catch (Exception failure) {
            ObjectNode err = mapper.createObjectNode();
            err.put("error", failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
            return toolResult(err, true);
        }
    }

    private Object dispatchTool(String name, JsonNode args) throws IOException {
        return switch (name) {
            case "get_operations" -> gateway.getOperations();
            case "get_families" -> gateway.getFamilies();
            case "get_system_resources" -> gateway.getSystemResources();
            case "run_operation" -> executeRun(args);
            case "get_run" -> gateway.getRun(parseUuid(requireText(args, "id")));
            case "get_run_summaries" -> listRunSummaries(args);
            case "get_routines" -> gateway.getRoutines();
            case "save_routine" -> {
                RoutineSource source = parseRoutineSource(args);
                gateway.saveRoutine(source);
                ObjectNode ok = mapper.createObjectNode();
                ok.put("saved", true);
                ok.put("className", source.className());
                yield ok;
            }
            case "compile_routine" -> {
                RoutineSource source = parseRoutineSource(args);
                CompilationResult compiled = gateway.compileRoutine(source);
                ObjectNode out = mapper.valueToTree(compiled);
                if (compiled.successful()) {
                    out.put("note", "Compiled successfully. Restart Core to discover newly compiled Routine classes.");
                }
                yield out;
            }
            case "delete_routine" -> {
                String className = requireText(args, "className");
                gateway.deleteRoutine(className);
                ObjectNode ok = mapper.createObjectNode();
                ok.put("deleted", true);
                ok.put("className", className);
                yield ok;
            }
            case "get_notifications" -> gateway.getNotifications();
            case "respond_notification" -> {
                UUID id = parseUuid(requireText(args, "id"));
                String answer = textOrNull(args, "answer");
                gateway.respondNotification(id, answer);
                ObjectNode ok = mapper.createObjectNode();
                ok.put("responded", true);
                ok.put("id", id.toString());
                yield ok;
            }
            case "read_logs" -> {
                int maxLines = args.has("maxLines") && args.get("maxLines").isInt()
                    ? args.get("maxLines").asInt()
                    : 200;
                ObjectNode out = mapper.createObjectNode();
                out.put("logs", gateway.readRecentLogs(maxLines));
                yield out;
            }
            case "stop_core" -> {
                long pid = gateway.stopCore();
                ObjectNode out = mapper.createObjectNode();
                out.put("stoppingPid", pid);
                yield out;
            }
            default -> throw new IllegalArgumentException("Unknown tool: " + name);
        };
    }

    private Object executeRun(JsonNode args) throws IOException {
        String operationClass = requireText(args, "operationClass");
        JsonNode inputNode = args.get("input");
        Object input = (inputNode == null || inputNode.isNull()) ? null : inputNode;
        String callerId = textOrNull(args, "callerId");
        if (callerId == null || callerId.isBlank()) {
            callerId = "mcp";
        }
        boolean await = args.has("await") && args.get("await").asBoolean(false);
        long timeoutMs = args.has("timeoutMs") && args.get("timeoutMs").isNumber()
            ? Math.max(100L, args.get("timeoutMs").asLong())
            : 60_000L;

        UUID runId = gateway.run(operationClass, input, callerId);
        if (!await) {
            ObjectNode out = mapper.createObjectNode();
            out.put("runId", runId.toString());
            out.put("callerId", callerId);
            return out;
        }

        long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
        RunDTO latest = gateway.getRun(runId);
        while (latest == null || (latest.finishedAt() == null && System.nanoTime() < deadline)) {
            try {
                Thread.sleep(25L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                break;
            }
            latest = gateway.getRun(runId);
        }
        return latest;
    }

    private List<RunSummary> listRunSummaries(JsonNode args) throws IOException {
        boolean sessionOnly = args.has("sessionOnly") && args.get("sessionOnly").asBoolean(false);
        String callerFilter = textOrNull(args, "callerId");
        int limit = args.has("limit") && args.get("limit").isInt() ? args.get("limit").asInt() : -1;

        List<RunSummary> summaries = gateway.getRunSummaries(sessionOnly);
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

    private RoutineSource parseRoutineSource(JsonNode args) {
        String className = requireText(args, "className");
        String title = textOrNull(args, "title");
        String description = textOrNull(args, "description");
        String family = textOrNull(args, "family");
        String inputType = textOrNull(args, "inputType");
        String outputType = textOrNull(args, "outputType");
        boolean resumable = args.has("resumable") && args.get("resumable").asBoolean(false);
        List<String> imports = stringList(args.get("imports"));
        List<String> sharedOps = stringList(args.get("sharedOperations"));
        String body = args.has("body") && !args.get("body").isNull() ? args.get("body").asText() : "";
        return new RoutineSource(
            className, title, description, family, inputType, outputType,
            resumable, imports, sharedOps, body
        );
    }

    private List<String> stringList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> items = new ArrayList<>();
        for (JsonNode element : node) {
            if (element != null && !element.isNull()) {
                items.add(element.asText());
            }
        }
        return items;
    }

    private ObjectNode routineSourceSchema() {
        ObjectNode props = mapper.createObjectNode();
        props.set("className", prop("string", "Fully qualified or simple class name of the Routine."));
        props.set("title", prop("string", "Optional short human-friendly title."));
        props.set("description", prop("string", "Optional human-readable description."));
        props.set("family", prop("string", "Optional Family interface name supplying I/O types."));
        props.set("inputType", prop("string", "Concrete input class name (used when family is empty)."));
        props.set("outputType", prop("string", "Concrete output class name (used when family is empty)."));
        props.set("resumable", prop("boolean", "Whether to generate a ResumableRoutine supporting checkpoint(...)."));
        props.set("imports", arrayProp("string", "Explicit Java class imports."));
        props.set("sharedOperations", arrayProp("string", "Optional shared Operation declarations ('<Type> <name>')."));
        props.set("body", prop("string", "Raw Java statements for the execute method body."));
        return schema(props, List.of("className", "body"));
    }

    private ObjectNode tool(String name, String description, ObjectNode inputSchema) {
        ObjectNode node = mapper.createObjectNode();
        node.put("name", name);
        node.put("description", description);
        node.set("inputSchema", inputSchema);
        return node;
    }

    private ObjectNode emptySchema() {
        return schema(mapper.createObjectNode(), List.of());
    }

    private ObjectNode schema(ObjectNode properties, List<String> required) {
        ObjectNode node = mapper.createObjectNode();
        node.put("type", "object");
        node.set("properties", properties);
        if (!required.isEmpty()) {
            ArrayNode req = mapper.createArrayNode();
            required.forEach(req::add);
            node.set("required", req);
        }
        return node;
    }

    private ObjectNode prop(String type, String description) {
        ObjectNode node = mapper.createObjectNode();
        if (type != null) {
            node.put("type", type);
        }
        node.put("description", description);
        return node;
    }

    private ObjectNode arrayProp(String itemType, String description) {
        ObjectNode node = mapper.createObjectNode();
        node.put("type", "array");
        ObjectNode items = mapper.createObjectNode();
        items.put("type", itemType);
        node.set("items", items);
        node.put("description", description);
        return node;
    }

    private ObjectNode toolResult(Object payload, boolean isError) {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode content = mapper.createArrayNode();
        ObjectNode text = mapper.createObjectNode();
        text.put("type", "text");
        text.put("text", mapper.writeValueAsString(payload));
        content.add(text);
        result.set("content", content);
        result.put("isError", isError);
        return result;
    }

    private ObjectNode jsonRpcResult(JsonNode id, ObjectNode result) {
        ObjectNode response = mapper.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id);
        response.set("result", result);
        return response;
    }

    private ObjectNode jsonRpcError(JsonNode id, int code, String message) {
        ObjectNode response = mapper.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id == null ? mapper.nullNode() : id);
        ObjectNode error = mapper.createObjectNode();
        error.put("code", code);
        error.put("message", message);
        response.set("error", error);
        return response;
    }

    private static String requireText(JsonNode node, String field) {
        String value = textOrNull(node, field);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required argument: " + field);
        }
        return value;
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field)) {
            return null;
        }
        JsonNode value = node.get(field);
        return (value == null || value.isNull()) ? null : value.asText();
    }

    private static UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException bad) {
            throw new IllegalArgumentException("Invalid UUID: " + raw);
        }
    }
}
