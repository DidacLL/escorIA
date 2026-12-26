package escoria.mcp;

import escoria.protocol.CompilationResult;
import escoria.protocol.FamilyDTO;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import escoria.protocol.SystemResources;
import escoria.protocol.TypeDTO;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
    void listsAllExpectedTools() {
        var server = new McpServer(new FakeGateway());
        ObjectNode list = server.handleLine("""
            {"jsonrpc":"2.0","id":3,"method":"tools/list"}
            """);
        JsonNode tools = list.path("result").path("tools");
        assertEquals(14, tools.size());
    }

    @Test
    void runsOperationWithAwaitAndFiltersSummaries() throws Exception {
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
    }

    @Test
    void savesAndCompilesRoutineAndReadsLogs() throws Exception {
        var fake = new FakeGateway();
        var server = new McpServer(fake);

        ObjectNode compile = server.handleLine("""
            {"jsonrpc":"2.0","id":20,"method":"tools/call","params":{
              "name":"compile_routine",
              "arguments":{
                "className":"escoria.routines.custom.Demo",
                "inputType":"java.lang.String",
                "outputType":"java.lang.String",
                "body":"return input;"
              }
            }}
            """);
        JsonNode payload = parseToolText(compile);
        assertTrue(payload.path("successful").asBoolean());
        assertTrue(payload.path("note").asText().contains("Restart Core"));
        assertNotNull(fake.lastRoutine);
        assertEquals("escoria.routines.custom.Demo", fake.lastRoutine.className());

        ObjectNode logs = server.handleLine("""
            {"jsonrpc":"2.0","id":21,"method":"tools/call","params":{"name":"read_logs","arguments":{"maxLines":10}}}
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

    private JsonNode parseToolText(ObjectNode response) throws Exception {
        assertFalse(response.path("result").path("isError").asBoolean());
        String text = response.path("result").path("content").get(0).path("text").asText();
        return mapper.readTree(text);
    }

    private final class FakeGateway implements CoreGateway {
        final UUID runId = UUID.fromString("11111111-2222-3333-4444-555555555555");
        String lastCallerId;
        RoutineSource lastRoutine;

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
            return new RunDTO(
                runId, "exp:1", "escoria.operations.demo.Echo",
                mapper.valueToTree("hello"), List.of(), mapper.valueToTree("ok"),
                Instant.parse("2026-12-26T10:00:00Z"),
                Instant.parse("2026-12-26T10:00:01Z"),
                null, null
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
        public long stopCore() {
            return 4242L;
        }

        @Override
        public String readRecentLogs(int maxLines) {
            return "line1\nline2";
        }
    }
}
