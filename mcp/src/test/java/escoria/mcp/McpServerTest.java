package escoria.mcp;

import escoria.protocol.CompilationResult;
import escoria.protocol.DeclaredEventDTO;
import escoria.protocol.FamilyDTO;
import escoria.protocol.LocalProtocol;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.Request;
import escoria.protocol.Response;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import escoria.protocol.SystemResources;
import escoria.protocol.TriggerDTO;
import escoria.protocol.TriggerTypeDTO;
import escoria.protocol.TypeDTO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpServerTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();

    @Test
    void initializePingAndNotification() {
        var server = new McpServer(new FakeGateway());

        ObjectNode init = server.handleLine("""
            {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26"}}
            """);
        assertEquals("2025-03-26", init.path("result").path("protocolVersion").asText());
        assertEquals("escoria-mcp", init.path("result").path("serverInfo").path("name").asText());
        assertTrue(init.path("result").path("capabilities").has("tools"));

        assertNull(server.handleLine("""
            {"jsonrpc":"2.0","method":"notifications/initialized"}
            """));

        ObjectNode ping = server.handleLine("""
            {"jsonrpc":"2.0","id":2,"method":"ping"}
            """);
        assertTrue(ping.path("result").isObject());
    }

    @Test
    void listsDevelopmentToolsWithoutOwnerInteractionOrCoreShutdown() {
        var server = new McpServer(new FakeGateway());
        ObjectNode list = server.handleLine("""
            {"jsonrpc":"2.0","id":3,"method":"tools/list"}
            """);
        JsonNode tools = list.path("result").path("tools");
        var names = new java.util.HashSet<String>();
        tools.forEach(tool -> names.add(tool.path("name").asText()));
        assertTrue(names.containsAll(List.of("get_operations", "compile_routine", "run_operation",
            "get_run", "create_trigger", "write_config_file")));
        assertFalse(names.contains("get_notifications"));
        assertFalse(names.contains("respond_notification"));
        assertFalse(names.contains("stop_core"));
    }

    @Test
    void missingRunReportsItsId() {
        var fake = new FakeGateway();
        fake.runVisible = false;
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(2), () -> {
            var failure = org.junit.jupiter.api.Assertions.assertThrows(IOException.class,
                () -> McpServer.awaitRun(fake, fake.runId, 100));
            assertTrue(failure.getMessage().contains(fake.runId.toString()));
        });
    }

    @Test
    void awaitingUsesSummariesAndFetchesRecordedMaterialOnce() throws IOException {
        var fake = new FakeGateway();
        fake.activePolls = 3;
        var run = McpServer.awaitRun(fake, fake.runId, 2_000);
        assertEquals(fake.runId, run.id());
        assertEquals(4, fake.summaryReads);
        assertEquals(1, fake.runReads);
    }

    @Test
    void returnsTheRecordedRunWithItsExecutionFailure() throws Exception {
        var fake = new FakeGateway();
        fake.runException = "Document file not found";
        var server = new McpServer(fake);
        ObjectNode response = server.handleLine("""
            {"jsonrpc":"2.0","id":11,"method":"tools/call","params":{
              "name":"run_operation",
              "arguments":{"operationClass":"escoria.operations.demo.Echo","input":"hello","await":true}
            }}
            """);
        var result = response.path("result");
        assertFalse(result.path("isError").asBoolean());
        var payload = mapper.readTree(result.path("content").get(0).path("text").asText());
        assertEquals(fake.runId.toString(), payload.path("id").asText());
        assertEquals(fake.runException, payload.path("exception").asText());
    }

    @Test
    void runsOperationWithAwaitStopAndFiltersSummaries() throws Exception {
        var fake = new FakeGateway();
        var server = new McpServer(fake);

        ObjectNode asyncCall = server.handleLine("""
            {"jsonrpc":"2.0","id":10,"method":"tools/call","params":{
              "name":"run_operation",
              "arguments":{"operationClass":"escoria.operations.demo.Echo","input":"hello","callerId":"exp:1"}
            }}
            """);
        JsonNode asyncPayload = parseToolText(asyncCall);
        assertEquals(fake.runId.toString(), asyncPayload.path("runId").asText());
        assertEquals("exp:1", fake.lastCallerId);

        ObjectNode awaitCall = server.handleLine("""
            {"jsonrpc":"2.0","id":11,"method":"tools/call","params":{
              "name":"run_operation",
              "arguments":{"operationClass":"escoria.operations.demo.Echo","input":"hello","callerId":"exp:1","await":true}
            }}
            """);
        JsonNode awaitPayload = parseToolText(awaitCall);
        assertEquals(fake.runId.toString(), awaitPayload.path("id").asText());
        assertEquals("ok", awaitPayload.path("output").asText());

        ObjectNode summaries = server.handleLine("""
            {"jsonrpc":"2.0","id":12,"method":"tools/call","params":{
              "name":"get_run_summaries",
              "arguments":{"callerId":"exp:1","limit":1}
            }}
            """);
        JsonNode arr = parseToolText(summaries);
        assertEquals(1, arr.size());
        assertEquals("exp:1", arr.get(0).path("callerId").asText());

        fake.activePolls = 1;
        ObjectNode active = server.handleLine("""
            {"jsonrpc":"2.0","id":13,"method":"tools/call","params":{
              "name":"get_run_summaries",
              "arguments":{"activeOnly":true}
            }}
            """);
        assertEquals(1, parseToolText(active).size());

        ObjectNode stop = server.handleLine("""
            {"jsonrpc":"2.0","id":14,"method":"tools/call","params":{
              "name":"stop_run",
              "arguments":{"id":"11111111-2222-3333-4444-555555555555"}
            }}
            """);
        assertTrue(parseToolText(stop).path("stopped").asBoolean());
    }

    @Test
    void handlesTriggersEventsRoutinesLogsAndConfigFiles() throws Exception {
        var fake = new FakeGateway();
        var server = new McpServer(fake);

        ObjectNode createTrigger = server.handleLine("""
            {"jsonrpc":"2.0","id":20,"method":"tools/call","params":{
              "name":"create_trigger",
              "arguments":{
                "triggerClass":"escoria.core.EventTrigger",
                "name":"On note",
                "operationClass":"escoria.operations.demo.Echo",
                "config":{"eventName":"note.saved"},
                "enabled":true
              }
            }}
            """);
        assertEquals(fake.triggerId.toString(), parseToolText(createTrigger).path("id").asText());

        ObjectNode toggle = server.handleLine("""
            {"jsonrpc":"2.0","id":21,"method":"tools/call","params":{
              "name":"set_trigger_enabled",
              "arguments":{"id":"22222222-3333-4444-5555-666666666666","enabled":false}
            }}
            """);
        assertFalse(parseToolText(toggle).path("enabled").asBoolean());

        ObjectNode declare = server.handleLine("""
            {"jsonrpc":"2.0","id":22,"method":"tools/call","params":{
              "name":"declare_event",
              "arguments":{"name":"note.saved","description":"When a note is saved"}
            }}
            """);
        assertTrue(parseToolText(declare).path("declared").asBoolean());

        ObjectNode emit = server.handleLine("""
            {"jsonrpc":"2.0","id":23,"method":"tools/call","params":{
              "name":"emit_event",
              "arguments":{"eventName":"note.saved","payload":{"title":"hi"}}
            }}
            """);
        assertEquals(fake.runId.toString(), parseToolText(emit).path("runIds").get(0).asText());

        ObjectNode fire = server.handleLine("""
            {"jsonrpc":"2.0","id":24,"method":"tools/call","params":{
              "name":"fire_trigger",
              "arguments":{"id":"22222222-3333-4444-5555-666666666666"}
            }}
            """);
        assertEquals(fake.runId.toString(), parseToolText(fire).path("runId").asText());

        ObjectNode compile = server.handleLine("""
            {"jsonrpc":"2.0","id":25,"method":"tools/call","params":{
              "name":"compile_routine",
              "arguments":{
                "className":"escoria.routines.custom.Demo",
                "inputFields":["String text","Long windowHandle"],
                "outputType":"java.lang.String",
                "body":"return input.text();"
              }
            }}
            """);
        JsonNode payload = parseToolText(compile);
        assertTrue(payload.path("successful").asBoolean());
        assertTrue(payload.path("note").asText().contains("Restart Core"));
        assertNotNull(fake.lastRoutine);
        assertEquals("escoria.routines.custom.Demo", fake.lastRoutine.className());
        assertEquals(List.of("String text", "Long windowHandle"), fake.lastRoutine.inputFields());

        ObjectNode writeCfg = server.handleLine("""
            {"jsonrpc":"2.0","id":26,"method":"tools/call","params":{
              "name":"write_config_file",
              "arguments":{"name":"escoria.properties","content":"llama.context=2048\\n"}
            }}
            """);
        assertTrue(parseToolText(writeCfg).path("written").asBoolean());

        ObjectNode readCfg = server.handleLine("""
            {"jsonrpc":"2.0","id":27,"method":"tools/call","params":{
              "name":"read_config_file",
              "arguments":{"name":"escoria.properties"}
            }}
            """);
        assertEquals("llama.context=2048\n", parseToolText(readCfg).path("content").asText());

        ObjectNode logs = server.handleLine("""
            {"jsonrpc":"2.0","id":28,"method":"tools/call","params":{"name":"read_logs","arguments":{"maxLines":10}}}
            """);
        assertEquals("line1\nline2", parseToolText(logs).path("logs").asText());
    }

    @Test
    void stdioLoopHandlesMultipleRequestsAndErrors() throws Exception {
        var server = new McpServer(new FakeGateway());
        String input = """
            {"jsonrpc":"2.0","id":1,"method":"ping"}
            {"jsonrpc":"2.0","method":"notifications/initialized"}
            {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"get_run","arguments":{"id":"not-a-uuid"}}}
            """;
        var out = new ByteArrayOutputStream();
        server.serve(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)), out);

        String[] lines = out.toString(StandardCharsets.UTF_8).trim().split("\\R");
        assertEquals(2, lines.length);
        assertEquals(1, mapper.readTree(lines[0]).path("id").asInt());
        assertTrue(mapper.readTree(lines[1]).path("result").path("isError").asBoolean());
    }

    @Test
    void blocksAllToolCallsWhenMcpDisabledInConfiguration() {
        var fake = new FakeGateway();
        fake.mcpEnabled = false;
        var server = new McpServer(fake);

        ObjectNode call = server.handleLine("""
            {"jsonrpc":"2.0","id":99,"method":"tools/call","params":{"name":"ping","arguments":{}}}
            """);
        assertTrue(call.path("result").path("isError").asBoolean());
        String text = call.path("result").path("content").get(0).path("text").asText();
        assertTrue(text.contains(CoreGateway.MCP_ENABLED_KEY));
    }

    @Test
    void liveGatewayConfigFilesAndLogsRespectRootAndRejectTraversal(@TempDir Path root) throws Exception {
        try (var live = new CoreGateway.Live(root)) {
            assertFalse(live.isMcpEnabled());
            assertEquals(List.of(), live.listConfigFiles());
            assertEquals("", live.readRecentLogs(10));

            live.writeConfigFile("escoria.properties", "onnx.provider=CPU\nmcp.enabled=true\n");
            assertTrue(live.isMcpEnabled());
            live.writeConfigFile("escoria.properties", "onnx.provider=CPU\nmcp.enabled=false\n");
            assertFalse(live.isMcpEnabled());

            live.writeConfigFile("prompts/summary.txt", "Summarize concisely.");
            assertEquals(List.of("escoria.properties", "prompts/summary.txt"), live.listConfigFiles());
            assertEquals("onnx.provider=CPU\nmcp.enabled=false\n", live.readConfigFile("escoria.properties"));

            assertThrows(IllegalArgumentException.class, () -> live.readConfigFile("../secret.txt"));
            assertThrows(IllegalArgumentException.class, () -> live.writeConfigFile("../escape.txt", "x"));
            assertThrows(IllegalArgumentException.class, () -> live.writeConfigFile("/abs.txt", "x"));

            Path logs = root.resolve("logs");
            Files.createDirectories(logs);
            Files.writeString(logs.resolve("core.log"), "a\nb\nc\n", StandardCharsets.UTF_8);
            assertEquals("b" + System.lineSeparator() + "c", live.readRecentLogs(2));
        }
    }

    @Test
    void liveGatewayRoundTripsPingOverAfUnixSocket(@TempDir Path root) throws Exception {
        Path socketPath = LocalProtocol.socketPath(root);
        Files.createDirectories(socketPath.getParent());
        Files.deleteIfExists(socketPath);

        try (ServerSocketChannel serverSocket = ServerSocketChannel.open(StandardProtocolFamily.UNIX)) {
            serverSocket.bind(UnixDomainSocketAddress.of(socketPath));
            Thread responder = Thread.ofPlatform().daemon().start(() -> {
                try (SocketChannel client = serverSocket.accept()) {
                    Request req = LocalProtocol.read(client, Request.class);
                    if (Request.PING.equals(req.method())) {
                        LocalProtocol.write(client, new Response(mapper.valueToTree(true), null));
                    }
                } catch (IOException ignored) {
                    // Test teardown.
                }
            });

            try (var live = new CoreGateway.Live(root)) {
                assertTrue(live.ping());
            }
            responder.join(2_000L);
        } finally {
            Files.deleteIfExists(socketPath);
        }
    }

    private JsonNode parseToolText(ObjectNode response) {
        assertFalse(response.path("result").path("isError").asBoolean());
        String text = response.path("result").path("content").get(0).path("text").asText();
        return mapper.readTree(text);
    }

    static final class FakeGateway implements CoreGateway {
        final UUID runId = UUID.fromString("11111111-2222-3333-4444-555555555555");
        final UUID triggerId = UUID.fromString("22222222-3333-4444-5555-666666666666");
        boolean mcpEnabled = true;
        boolean runVisible = true;
        int activePolls;
        int summaryReads;
        int runReads;
        String runException;
        String lastCallerId;
        RoutineSource lastRoutine;
        String savedConfigContent = "";

        @Override
        public boolean isMcpEnabled() {
            return mcpEnabled;
        }

        @Override
        public boolean ping() {
            return true;
        }

        @Override
        public List<OperationDTO> getOperations() {
            return List.of(new OperationDTO(
                "escoria.operations.demo.Echo", "Echo", "Test op",
                new TypeDTO("java.lang.String", "STRING", null, List.of(), List.of()),
                new TypeDTO("java.lang.String", "STRING", null, List.of(), List.of()),
                List.of()
            ));
        }

        @Override
        public List<FamilyDTO> getFamilies() {
            return List.of();
        }

        @Override
        public SystemResources getSystemResources() {
            return null;
        }

        @Override
        public UUID run(String operationClass, Object input, String callerId) {
            lastCallerId = callerId;
            return runId;
        }

        @Override
        public RunDTO getRun(UUID id) {
            runReads++;
            if (!runVisible) return null;
            return new RunDTO(
                runId, "exp:1", "escoria.operations.demo.Echo",
                McpServer.MAPPER.valueToTree("hello"), List.of(), McpServer.MAPPER.valueToTree("ok"),
                Instant.parse("2026-12-26T10:00:00Z"),
                Instant.parse("2026-12-26T10:00:01Z"),
                runException, null
            );
        }

        @Override
        public List<RunSummary> getRunSummaries(boolean sessionOnly) {
            return List.of(
                new RunSummary(runId, "exp:1", "escoria.operations.demo.Echo",
                    Instant.parse("2026-12-26T10:00:00Z"), Instant.parse("2026-12-26T10:00:01Z"), false),
                new RunSummary(UUID.randomUUID(), "dashboard", "escoria.operations.demo.Other",
                    Instant.parse("2026-12-26T10:00:00Z"), Instant.parse("2026-12-26T10:00:01Z"), false)
            );
        }

        @Override
        public List<RunSummary> getActiveRunSummaries() {
            summaryReads++;
            if (activePolls <= 0) return List.of();
            activePolls--;
            return List.of(
                new RunSummary(runId, "exp:1", "escoria.operations.demo.Echo",
                    Instant.parse("2026-12-26T10:00:00Z"), null, false)
            );
        }

        @Override
        public boolean stopRun(UUID id) {
            return runId.equals(id);
        }

        @Override
        public List<RoutineSource> getRoutines() {
            return lastRoutine == null ? List.of() : List.of(lastRoutine);
        }

        @Override
        public void saveRoutine(RoutineSource source) {
            lastRoutine = source;
        }

        @Override
        public CompilationResult compileRoutine(RoutineSource source) {
            lastRoutine = source;
            return new CompilationResult(true, List.of());
        }

        @Override
        public void deleteRoutine(String className) {}

        @Override
        public List<Notification> getNotifications() {
            return List.of();
        }

        @Override
        public void respondNotification(UUID id, String answer) {}

        @Override
        public List<TriggerTypeDTO> getTriggerTypes() {
            return List.of();
        }

        @Override
        public List<TriggerDTO> getTriggers() {
            return List.of();
        }

        @Override
        public TriggerDTO createTrigger(
            String triggerClass,
            String name,
            String operationClass,
            Object input,
            Object config,
            boolean enabled
        ) {
            return new TriggerDTO(
                triggerId, triggerClass, name, operationClass,
                input == null ? null : McpServer.MAPPER.valueToTree(input),
                config == null ? null : McpServer.MAPPER.valueToTree(config),
                enabled
            );
        }

        @Override
        public TriggerDTO updateTrigger(
            UUID id,
            String name,
            String operationClass,
            Object input,
            Object config,
            boolean enabled
        ) {
            return new TriggerDTO(
                id, "escoria.core.EventTrigger", name, operationClass,
                input == null ? null : McpServer.MAPPER.valueToTree(input),
                config == null ? null : McpServer.MAPPER.valueToTree(config),
                enabled
            );
        }

        @Override
        public TriggerDTO setTriggerEnabled(UUID id, boolean enabled) {
            return new TriggerDTO(
                id, "escoria.core.EventTrigger", "On note", "escoria.operations.demo.Echo",
                null, null, enabled
            );
        }

        @Override
        public void deleteTrigger(UUID id) {}

        @Override
        public void declareEvent(String name, String description) {}

        @Override
        public List<DeclaredEventDTO> getDeclaredEvents() {
            return List.of(new DeclaredEventDTO("note.saved", "When a note is saved"));
        }

        @Override
        public List<UUID> emitEvent(String eventName, Object payload) {
            return List.of(runId);
        }

        @Override
        public UUID fireTrigger(UUID id, Object payload) {
            return runId;
        }

        @Override
        public long stopCore() {
            return 4242L;
        }

        @Override
        public String readRecentLogs(int maxLines) {
            return "line1\nline2";
        }

        @Override
        public List<String> listConfigFiles() {
            return List.of("escoria.properties");
        }

        @Override
        public String readConfigFile(String name) {
            return savedConfigContent;
        }

        @Override
        public void writeConfigFile(String name, String content) {
            savedConfigContent = content;
        }
    }
}
