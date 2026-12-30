package escoria.mcp;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.CompilationResult;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Thin command-line consumer over {@link CoreGateway} ({@code local-protocol}).
 *
 * <p>Exposes raw script-friendly CLI endpoints outputting JSON to {@code stdout} and diagnostics
 * to {@code stderr}, plus an {@code mcp} subcommand that serves {@link McpServer} over stdio.
 * Performs no domain logic and carries no dependency on {@code escoria.core}.
 */
public final class EscoriaCli {

    static final int EXIT_OK = 0;
    static final int EXIT_ERROR = 1;
    static final int EXIT_USAGE = 2;

    private static final ObjectMapper MAPPER = McpServer.MAPPER;

    private final CoreGateway gateway;
    private final InputStream in;
    private final PrintStream out;
    private final PrintStream err;

    public EscoriaCli(CoreGateway gateway, InputStream in, PrintStream out, PrintStream err) {
        this.gateway = Objects.requireNonNull(gateway, "gateway");
        this.in = Objects.requireNonNull(in, "in");
        this.out = Objects.requireNonNull(out, "out");
        this.err = Objects.requireNonNull(err, "err");
    }

    public static void main(String[] args) {
        ParsedRoot parsed;
        try {
            parsed = extractRootOption(args == null ? new String[0] : args);
        } catch (IllegalArgumentException badArgs) {
            System.err.println(badArgs.getMessage());
            System.exit(EXIT_USAGE);
            return;
        }
        int exitCode;
        try (var gateway = new CoreGateway.Live(parsed.root())) {
            exitCode = new EscoriaCli(gateway, System.in, System.out, System.err)
                .execute(parsed.remainingArgs());
        } catch (IOException failure) {
            System.err.println(failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
            exitCode = EXIT_ERROR;
        }
        System.exit(exitCode);
    }

    record ParsedRoot(Path root, String[] remainingArgs) {}

    static ParsedRoot extractRootOption(String[] args) {
        Path root = ApplicationPaths.ROOT;
        List<String> remaining = new ArrayList<>(args.length);
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (ApplicationPaths.ROOT_ARGUMENT.equals(arg)) {
                if (i + 1 >= args.length || args[i + 1].isBlank()) {
                    throw new IllegalArgumentException("--root requires a directory path");
                }
                root = Path.of(args[++i]);
            } else {
                remaining.add(arg);
            }
        }
        return new ParsedRoot(root, remaining.toArray(String[]::new));
    }

    /** Executes a single CLI command and returns a POSIX-style exit code. */
    public int execute(String... args) {
        if (args == null || args.length == 0) {
            printUsage(out);
            return EXIT_USAGE;
        }
        String command = args[0];
        if ("help".equals(command) || "--help".equals(command) || "-h".equals(command)) {
            printUsage(out);
            return EXIT_OK;
        }
        String[] tail = Arrays.copyOfRange(args, 1, args.length);
        try {
            if ("mcp".equals(command)) {
                new McpServer(gateway).serve(in, out);
                return EXIT_OK;
            }
            Object result = dispatch(command, tail);
            out.println(MAPPER.writeValueAsString(result));
            if ("run".equals(command) && result instanceof RunDTO run) {
                if (run.finishedAt() == null || run.exception() != null) return EXIT_ERROR;
            }
            if (result instanceof CompilationResult compilation && !compilation.successful()) return EXIT_ERROR;
            return EXIT_OK;
        } catch (IllegalArgumentException usageError) {
            err.println(usageError.getMessage());
            return EXIT_USAGE;
        } catch (Exception failure) {
            err.println(failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
            return EXIT_ERROR;
        }
    }

    private Object dispatch(String command, String[] args) throws IOException {
        return switch (command) {
            case "ping" -> {
                ObjectNode outNode = MAPPER.createObjectNode();
                outNode.put("ok", gateway.ping());
                yield outNode;
            }
            case "operations" -> gateway.getOperations();
            case "families" -> gateway.getFamilies();
            case "resources" -> gateway.getSystemResources();
            case "run" -> handleRun(args);
            case "run-get" -> gateway.getRun(McpServer.parseUuid(requireArg(args, 0, "run-get <uuid>")));
            case "runs" -> handleRuns(args);
            case "stop-run" -> {
                UUID id = McpServer.parseUuid(requireArg(args, 0, "stop-run <uuid>"));
                ObjectNode outNode = MAPPER.createObjectNode();
                outNode.put("id", id.toString());
                outNode.put("stopped", gateway.stopRun(id));
                yield outNode;
            }
            case "routines" -> gateway.getRoutines();
            case "routine-save" -> {
                JsonNode json = readJsonSpec(requireArg(args, 0, "routine-save <json|@file|->"));
                RoutineSource source = McpServer.parseRoutineSource(json);
                gateway.saveRoutine(source);
                ObjectNode ok = MAPPER.createObjectNode();
                ok.put("saved", true);
                ok.put("className", source.className());
                yield ok;
            }
            case "routine-compile" -> {
                JsonNode json = readJsonSpec(requireArg(args, 0, "routine-compile <json|@file|->"));
                RoutineSource source = McpServer.parseRoutineSource(json);
                CompilationResult compiled = gateway.compileRoutine(source);
                yield compiled;
            }
            case "routine-delete" -> {
                String className = requireArg(args, 0, "routine-delete <className>");
                gateway.deleteRoutine(className);
                ObjectNode ok = MAPPER.createObjectNode();
                ok.put("deleted", true);
                ok.put("className", className);
                yield ok;
            }
            case "notifications" -> gateway.getNotifications();
            case "respond" -> {
                UUID id = McpServer.parseUuid(requireArg(args, 0, "respond <uuid> [answer]"));
                String answer = args.length > 1 ? args[1] : null;
                gateway.respondNotification(id, answer);
                ObjectNode ok = MAPPER.createObjectNode();
                ok.put("responded", true);
                ok.put("id", id.toString());
                yield ok;
            }
            case "trigger-types" -> gateway.getTriggerTypes();
            case "triggers" -> gateway.getTriggers();
            case "trigger-create" -> handleTriggerCreate(args);
            case "trigger-update" -> handleTriggerUpdate(args);
            case "trigger-enable" -> {
                UUID id = McpServer.parseUuid(requireArg(args, 0, "trigger-enable <uuid> <true|false>"));
                boolean enabled = parseBooleanStrict(requireArg(args, 1, "trigger-enable <uuid> <true|false>"));
                yield gateway.setTriggerEnabled(id, enabled);
            }
            case "trigger-delete" -> {
                UUID id = McpServer.parseUuid(requireArg(args, 0, "trigger-delete <uuid>"));
                gateway.deleteTrigger(id);
                ObjectNode ok = MAPPER.createObjectNode();
                ok.put("deleted", true);
                ok.put("id", id.toString());
                yield ok;
            }
            case "events" -> gateway.getDeclaredEvents();
            case "event-declare" -> {
                String name = requireArg(args, 0, "event-declare <name> [description]");
                String description = args.length > 1 ? args[1] : null;
                gateway.declareEvent(name, description);
                ObjectNode ok = MAPPER.createObjectNode();
                ok.put("declared", true);
                ok.put("name", name);
                yield ok;
            }
            case "emit" -> {
                String eventName = requireArg(args, 0, "emit <eventName> [payloadJson|@file|-]");
                Object payload = args.length > 1 ? readOptionalJsonSpec(args[1]) : null;
                List<UUID> runIds = gateway.emitEvent(eventName, payload);
                ObjectNode outNode = MAPPER.createObjectNode();
                outNode.put("eventName", eventName);
                ArrayNode ids = MAPPER.createArrayNode();
                for (UUID runId : runIds) {
                    ids.add(runId.toString());
                }
                outNode.set("runIds", ids);
                yield outNode;
            }
            case "fire-trigger" -> {
                UUID id = McpServer.parseUuid(requireArg(args, 0, "fire-trigger <uuid> [payloadJson|@file|-]"));
                Object payload = args.length > 1 ? readOptionalJsonSpec(args[1]) : null;
                UUID runId = gateway.fireTrigger(id, payload);
                ObjectNode outNode = MAPPER.createObjectNode();
                outNode.put("triggerId", id.toString());
                if (runId == null) {
                    outNode.putNull("runId");
                } else {
                    outNode.put("runId", runId.toString());
                }
                yield outNode;
            }
            case "logs" -> {
                int maxLines = args.length > 0 ? parsePositiveInt(args[0], "maxLines") : 200;
                ObjectNode outNode = MAPPER.createObjectNode();
                outNode.put("logs", gateway.readRecentLogs(maxLines));
                yield outNode;
            }
            case "config-list" -> gateway.listConfigFiles();
            case "config-read" -> {
                String name = requireArg(args, 0, "config-read <name>");
                ObjectNode outNode = MAPPER.createObjectNode();
                outNode.put("name", name);
                outNode.put("content", gateway.readConfigFile(name));
                yield outNode;
            }
            case "config-write" -> {
                String name = requireArg(args, 0, "config-write <name> <content|@file|->");
                String spec = requireArg(args, 1, "config-write <name> <content|@file|->");
                String content = readTextSpec(spec);
                gateway.writeConfigFile(name, content);
                ObjectNode outNode = MAPPER.createObjectNode();
                outNode.put("written", true);
                outNode.put("name", name);
                yield outNode;
            }
            case "stop-core" -> {
                ObjectNode outNode = MAPPER.createObjectNode();
                outNode.put("stoppingPid", gateway.stopCore());
                yield outNode;
            }
            default -> throw new IllegalArgumentException("Unknown command: " + command);
        };
    }

    private Object handleRun(String[] args) throws IOException {
        if (args.length == 0) {
            throw new IllegalArgumentException(
                "Usage: run <operationClass> [inputJson|@file|-] [--caller <id>] [--await] [--timeout <ms>]");
        }
        String operationClass = args[0];
        String inputSpec = null;
        String callerId = "cli";
        boolean await = false;
        long timeoutMs = 60_000L;

        for (int i = 1; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--caller" -> {
                    if (i + 1 >= args.length) {
                        throw new IllegalArgumentException("--caller requires a value");
                    }
                    callerId = args[++i];
                }
                case "--await" -> await = true;
                case "--timeout" -> {
                    if (i + 1 >= args.length) {
                        throw new IllegalArgumentException("--timeout requires milliseconds");
                    }
                    timeoutMs = parsePositiveLong(args[++i], "--timeout");
                }
                default -> {
                    if (arg.startsWith("--")) {
                        throw new IllegalArgumentException("Unknown option for run: " + arg);
                    }
                    if (inputSpec != null) {
                        throw new IllegalArgumentException("Unexpected extra argument for run: " + arg);
                    }
                    inputSpec = arg;
                }
            }
        }

        Object input = inputSpec == null ? null : readOptionalJsonSpec(inputSpec);
        UUID runId = gateway.run(operationClass, input, callerId);
        if (!await) {
            ObjectNode outNode = MAPPER.createObjectNode();
            outNode.put("runId", runId.toString());
            outNode.put("callerId", callerId);
            return outNode;
        }
        return McpServer.awaitRun(gateway, runId, timeoutMs);
    }

    private Object handleRuns(String[] args) throws IOException {
        boolean sessionOnly = false;
        boolean activeOnly = false;
        String callerId = null;
        int limit = -1;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--session" -> sessionOnly = true;
                case "--active" -> activeOnly = true;
                case "--caller" -> {
                    if (i + 1 >= args.length) {
                        throw new IllegalArgumentException("--caller requires a value");
                    }
                    callerId = args[++i];
                }
                case "--limit" -> {
                    if (i + 1 >= args.length) {
                        throw new IllegalArgumentException("--limit requires an integer");
                    }
                    limit = parsePositiveInt(args[++i], "--limit");
                }
                default -> throw new IllegalArgumentException("Unknown option for runs: " + arg);
            }
        }
        return McpServer.filterRunSummaries(gateway, sessionOnly, activeOnly, callerId, limit);
    }

    private Object handleTriggerCreate(String[] args) throws IOException {
        JsonNode json = readJsonSpec(requireArg(args, 0, "trigger-create <json|@file|->"));
        String triggerClass = McpServer.requireText(json, "triggerClass");
        String name = McpServer.requireText(json, "name");
        String operationClass = McpServer.requireText(json, "operationClass");
        Object input = McpServer.optionalJson(json, "input");
        Object config = McpServer.optionalJson(json, "config");
        boolean enabled = !json.has("enabled") || McpServer.requireBoolean(json, "enabled");
        return gateway.createTrigger(triggerClass, name, operationClass, input, config, enabled);
    }

    private Object handleTriggerUpdate(String[] args) throws IOException {
        if (args.length == 0) {
            throw new IllegalArgumentException("Usage: trigger-update [uuid] <json|@file|->");
        }
        UUID id;
        JsonNode json;
        if (args.length >= 2) {
            id = McpServer.parseUuid(args[0]);
            json = readJsonSpec(args[1]);
        } else {
            json = readJsonSpec(args[0]);
            id = McpServer.parseUuid(McpServer.requireText(json, "id"));
        }
        String name = McpServer.requireText(json, "name");
        String operationClass = McpServer.requireText(json, "operationClass");
        Object input = McpServer.optionalJson(json, "input");
        Object config = McpServer.optionalJson(json, "config");
        boolean enabled = McpServer.requireBoolean(json, "enabled");
        return gateway.updateTrigger(id, name, operationClass, input, config, enabled);
    }

    private JsonNode readJsonSpec(String spec) throws IOException {
        String raw = readTextSpec(spec);
        try {
            JsonNode parsed = MAPPER.readTree(raw);
            if (parsed == null || !parsed.isObject()) {
                throw new IllegalArgumentException("Expected a JSON object payload");
            }
            return parsed;
        } catch (IllegalArgumentException already) {
            throw already;
        } catch (Exception parseError) {
            throw new IllegalArgumentException("Invalid JSON payload: " + parseError.getMessage(), parseError);
        }
    }

    private Object readOptionalJsonSpec(String spec) throws IOException {
        String raw = readTextSpec(spec);
        if (raw.isBlank()) {
            return null;
        }
        try {
            JsonNode parsed = MAPPER.readTree(raw);
            return (parsed == null || parsed.isNull()) ? null : parsed;
        } catch (Exception parseError) {
            throw new IllegalArgumentException("Invalid JSON argument: " + parseError.getMessage(), parseError);
        }
    }

    private String readTextSpec(String spec) throws IOException {
        if ("-".equals(spec)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        if (spec.startsWith("@") && spec.length() > 1) {
            Path file = Path.of(spec.substring(1));
            return Files.readString(file, StandardCharsets.UTF_8);
        }
        return spec;
    }

    private static String requireArg(String[] args, int index, String usage) {
        if (args == null || index >= args.length || args[index] == null || args[index].isBlank()) {
            throw new IllegalArgumentException("Usage: " + usage);
        }
        return args[index];
    }

    private static boolean parseBooleanStrict(String raw) {
        if ("true".equalsIgnoreCase(raw)) {
            return true;
        }
        if ("false".equalsIgnoreCase(raw)) {
            return false;
        }
        throw new IllegalArgumentException("Expected 'true' or 'false', got: " + raw);
    }

    private static int parsePositiveInt(String raw, String name) {
        try {
            int value = Integer.parseInt(raw);
            if (value <= 0) {
                throw new IllegalArgumentException(name + " must be positive");
            }
            return value;
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(name + " must be an integer: " + raw);
        }
    }

    private static long parsePositiveLong(String raw, String name) {
        try {
            long value = Long.parseLong(raw);
            if (value <= 0) {
                throw new IllegalArgumentException(name + " must be positive");
            }
            return value;
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(name + " must be an integer: " + raw);
        }
    }

    private static void printUsage(PrintStream stream) {
        stream.println("""
            Usage: escorIA-cli [--root <dir>] <command> [args...]

            Commands (JSON output on stdout):
              ping
              operations
              families
              resources
              run <operationClass> [inputJson|@file|-] [--caller <id>] [--await] [--timeout <ms>]
              run-get <uuid>
              runs [--session|--active] [--caller <id>] [--limit <n>]
              stop-run <uuid>
              routines
              routine-save <json|@file|->
              routine-compile <json|@file|->
              routine-delete <className>
              notifications
              respond <uuid> [answer]
              trigger-types
              triggers
              trigger-create <json|@file|->
              trigger-update [uuid] <json|@file|->
              trigger-enable <uuid> <true|false>
              trigger-delete <uuid>
              events
              event-declare <name> [description]
              emit <eventName> [payloadJson|@file|-]
              fire-trigger <uuid> [payloadJson|@file|-]
              logs [maxLines]
              config-list
              config-read <name>
              config-write <name> <content|@file|->
              stop-core
              mcp
            """);
    }
}
