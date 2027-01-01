package escoria.mcp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EscoriaCliTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();

    @Test
    void extractsRootOptionAnywhereInArgs() {
        var parsed = EscoriaCli.extractRootOption(new String[] {"--root", "C:/tmp/root", "ping"});
        assertEquals(Path.of("C:/tmp/root"), parsed.root());
        assertArrayEquals(new String[] {"ping"}, parsed.remainingArgs());

        assertThrows(IllegalArgumentException.class,
            () -> EscoriaCli.extractRootOption(new String[] {"--root"}));
    }

    @Test
    void executesCoreCommandsAndOutputsJson(@TempDir Path tempDir) throws Exception {
        var fake = new McpServerTest.FakeGateway();

        Result ping = runCli(fake, "", "ping");
        assertEquals(EscoriaCli.EXIT_OK, ping.exitCode());
        assertTrue(mapper.readTree(ping.stdout()).path("ok").asBoolean());

        Result runAsync = runCli(fake, "", "run", "escoria.operations.demo.Echo", "\"hello\"", "--caller", "script-1");
        assertEquals(EscoriaCli.EXIT_OK, runAsync.exitCode());
        assertEquals(fake.runId.toString(), mapper.readTree(runAsync.stdout()).path("runId").asText());
        assertEquals("script-1", fake.lastCallerId);

        Result runAwait = runCli(fake, "", "run", "escoria.operations.demo.Echo", "--await");
        assertEquals(EscoriaCli.EXIT_OK, runAwait.exitCode());
        assertEquals("ok", mapper.readTree(runAwait.stdout()).path("output").asText());

        fake.activePolls = 1;
        Result runsActive = runCli(fake, "", "runs", "--active");
        assertEquals(EscoriaCli.EXIT_OK, runsActive.exitCode());
        assertEquals(1, mapper.readTree(runsActive.stdout()).size());

        Result stopRun = runCli(fake, "", "stop-run", fake.runId.toString());
        assertEquals(EscoriaCli.EXIT_OK, stopRun.exitCode());
        assertTrue(mapper.readTree(stopRun.stdout()).path("stopped").asBoolean());

        Path routineFile = tempDir.resolve("routine.json");
        Files.writeString(routineFile, """
            {"className":"escoria.routines.custom.CliDemo","inputType":"java.lang.String","outputType":"java.lang.String","body":"return input;"}
            """, StandardCharsets.UTF_8);
        Result compile = runCli(fake, "", "routine-compile", "@" + routineFile);
        assertEquals(EscoriaCli.EXIT_OK, compile.exitCode());
        assertTrue(mapper.readTree(compile.stdout()).path("successful").asBoolean());

        Result emit = runCli(fake, "{\"k\":1}", "emit", "note.saved", "-");
        assertEquals(EscoriaCli.EXIT_OK, emit.exitCode());
        assertEquals(fake.runId.toString(), mapper.readTree(emit.stdout()).path("runIds").get(0).asText());

        Result toggle = runCli(fake, "", "trigger-enable", fake.triggerId.toString(), "false");
        assertEquals(EscoriaCli.EXIT_OK, toggle.exitCode());
        assertFalse(mapper.readTree(toggle.stdout()).path("enabled").asBoolean());

        Result writeCfg = runCli(fake, "llama.context=4096\n", "config-write", "escoria.properties", "-");
        assertEquals(EscoriaCli.EXIT_OK, writeCfg.exitCode());
        Result readCfg = runCli(fake, "", "config-read", "escoria.properties");
        assertEquals(EscoriaCli.EXIT_OK, readCfg.exitCode());
        assertEquals("llama.context=4096\n", mapper.readTree(readCfg.stdout()).path("content").asText());
    }

    @Test
    void mcpSubcommandServesJsonRpcOverStdio() {
        var fake = new McpServerTest.FakeGateway();
        Result res = runCli(fake, """
            {"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"ping","arguments":{}}}
            """, "mcp");
        assertEquals(EscoriaCli.EXIT_OK, res.exitCode());
        JsonNode rpc = mapper.readTree(res.stdout().trim());
        assertEquals(7, rpc.path("id").asInt());
        assertFalse(rpc.path("result").path("isError").asBoolean());
    }

    @Test
    void returnsUsageExitCodeOnInvalidCommandOrArgs() {
        var fake = new McpServerTest.FakeGateway();
        assertEquals(EscoriaCli.EXIT_USAGE, runCli(fake, "").exitCode());
        assertEquals(EscoriaCli.EXIT_USAGE, runCli(fake, "", "no-such-cmd").exitCode());
        assertEquals(EscoriaCli.EXIT_USAGE, runCli(fake, "", "run-get", "not-a-uuid").exitCode());
        assertEquals(EscoriaCli.EXIT_OK, runCli(fake, "", "--help").exitCode());
    }

    private record Result(int exitCode, String stdout, String stderr) {}

    private Result runCli(CoreGateway gateway, String stdin, String... args) {
        var in = new ByteArrayInputStream(stdin.getBytes(StandardCharsets.UTF_8));
        var outBuf = new ByteArrayOutputStream();
        var errBuf = new ByteArrayOutputStream();
        int code = new EscoriaCli(
            gateway,
            in,
            new PrintStream(outBuf, true, StandardCharsets.UTF_8),
            new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        ).execute(args);
        return new Result(
            code,
            outBuf.toString(StandardCharsets.UTF_8),
            errBuf.toString(StandardCharsets.UTF_8)
        );
    }
}
