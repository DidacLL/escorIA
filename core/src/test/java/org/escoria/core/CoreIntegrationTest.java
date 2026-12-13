package org.escoria.core;

import org.escoria.protocol.CoreClient;
import org.escoria.protocol.LocalProtocol.Event;
import org.escoria.protocol.LocalProtocol.Request;
import org.escoria.protocol.LocalProtocol.Response;
import org.escoria.protocol.LocalProtocol.Routine;
import org.escoria.toolkit.Toolkit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class CoreIntegrationTest {
    @TempDir Path home;

    /** The process can initiate and compose Operations without a server or frontend. */
    @Test void coreExecutesIndependentJava() throws Exception {
        try (Core core = new Core(home.resolve("target/classes"), home.resolve("routines"))) {
            var id = core.execute(new Operation<String, String>() {
                @Override public String execute(String input) { return new FooOperation().execute(input) + "!"; }
            }, "Ada");
            assertEquals("Hello Ada!", core.execution(id).get(10, TimeUnit.SECONDS));
            assertEquals(FooOperation.class.getName(), core.createOperation(FooOperation.class.getName()).getClass().getName());
        }
    }

    /** An Operation requests text through the Core, independently of the frontend lifetime. */
    public static final class AskOperation extends Operation<String, String> {
        @Override public String execute(String input) { return Toolkit.requestText(input).join(); }
    }
    public static final class ArgsOnly extends Operation<String, String> {
        public ArgsOnly(String ignored) {}
        @Override public String execute(String input) { return input; }
    }

    @Test void independentClientAuthorsAndRunsRoutinesAndReceivesInteractions() throws Exception {
        int port;
        try (ServerSocket free = new ServerSocket(0)) { port = free.getLocalPort(); }
        Process process = startCore(port);
        CoreClient client = new CoreClient(port);
        try {
            awaitCore(client, process);
            List<?> operations = (List<?>) request(client, "operations", null, null).value();
            assertTrue(operations.stream().map(Object::toString).anyMatch(s -> s.contains(FooOperation.class.getName())));
            assertFalse(operations.stream().map(Object::toString).anyMatch(s -> s.contains(ArgsOnly.class.getName())));

            Routine broken = new Routine("example.Saved", "String", "String", List.of(), "return ;");
            request(client, "saveRoutine", null, broken);
            assertEquals(broken, client.convert(request(client, "routine", broken.className(), null).value(), Routine.class));
            Map<?, ?> failure = (Map<?, ?>) request(client, "compileRoutine", broken.className(), null).value();
            assertEquals(false, failure.get("compiled"));
            assertFalse(String.valueOf(failure.get("diagnostics")).isBlank());
            stop(process);
            process = startCore(port);
            awaitCore(client, process);
            assertEquals(broken, client.convert(request(client, "routine", broken.className(), null).value(), Routine.class));
            Routine fixed = new Routine("example.Saved", "String", "String", List.of(),
                    "// Saved body\nreturn new org.escoria.core.FooOperation().execute(input) + \"!\";");
            request(client, "saveRoutine", null, fixed);
            assertEquals(true, ((Map<?, ?>) request(client, "compileRoutine", fixed.className(), null).value()).get("compiled"));
            assertEquals(List.of(fixed.className()), request(client, "routines", null, null).value());
            assertFalse(java.nio.file.Files.exists(home.resolve("java/example/Saved.java")));

            var firstQueue = new LinkedBlockingQueue<Event>();
            try (Socket first = client.register(firstQueue::add)) {
                String id = (String) request(client, "execute", AskOperation.class.getName(), "question").value();
                Event question = firstQueue.poll(10, TimeUnit.SECONDS);
                assertNotNull(question);
                assertEquals("question", question.value());
                first.close();
                var secondQueue = new LinkedBlockingQueue<Event>();
                try (Socket second = client.register(secondQueue::add)) {
                    Event replay = secondQueue.poll(10, TimeUnit.SECONDS);
                    assertNotNull(replay);
                    assertEquals(question.id(), replay.id());
                    client.reply(replay.id(), "answer");
                    Map<?, ?> result = awaitExecution(client, id);
                    assertEquals("answer", result.get("result"));
                    List<?> activity = (List<?>) request(client, "executions", null, null).value();
                    Map<?, ?> entry = (Map<?, ?>) activity.stream().map(Map.class::cast).filter(e -> id.equals(e.get("id"))).findFirst().orElseThrow();
                    assertNull(entry.get("result"));
                    String idA = (String) request(client, "execute", AskOperation.class.getName(), "first").value();
                    String idB = (String) request(client, "execute", AskOperation.class.getName(), "second").value();
                    Event a = secondQueue.poll(10, TimeUnit.SECONDS);
                    if (a != null && "replied".equals(a.type())) a = secondQueue.poll(10, TimeUnit.SECONDS);
                    Event b = secondQueue.poll(10, TimeUnit.SECONDS);
                    assertNotNull(a); assertNotNull(b);
                    Event firstQuestion = "first".equals(a.value()) ? a : b;
                    Event secondQuestion = firstQuestion == a ? b : a;
                    client.reply(secondQuestion.id(), "B");
                    client.reply(firstQuestion.id(), "A");
                    assertEquals("A", awaitExecution(client, idA).get("result"));
                    assertEquals("B", awaitExecution(client, idB).get("result"));
                }
            }
            stop(process);
            process = startCore(port);
            awaitCore(client, process);
            assertEquals(fixed, client.convert(request(client, "routine", fixed.className(), null).value(), Routine.class));
            String id = (String) request(client, "execute", fixed.className(), "Ada").value();
            assertEquals("Hello Ada!", awaitExecution(client, id).get("result"));
        } finally { stop(process); }
    }

    @Test void stalledFrontendDoesNotBlockAnotherFrontend() throws Exception {
        try (Core core = new Core(home.resolve("target/classes"), home.resolve("routines"));
             CoreServer server = new CoreServer(core, 0)) {
            Thread serving = Thread.ofPlatform().start(() -> {
                try { server.serve(); } catch (IOException ignored) { }
            });
            try (Socket stalled = new Socket(java.net.InetAddress.getLoopbackAddress(), server.port())) {
                stalled.setReceiveBufferSize(1024);
                var out = new java.io.PrintWriter(stalled.getOutputStream(), true, java.nio.charset.StandardCharsets.UTF_8);
                var in = new java.io.BufferedReader(new java.io.InputStreamReader(stalled.getInputStream(), java.nio.charset.StandardCharsets.UTF_8));
                out.println("{\"action\":\"register\"}");
                assertNotNull(in.readLine());
                var large = core.requestInteraction("large", "x".repeat(16_000_000));
                String largeId = core.pendingInteractions().getFirst().id();
                core.reply(largeId, "done");
                assertEquals("done", large.get(5, TimeUnit.SECONDS));
                CoreClient client = new CoreClient(server.port());
                var received = new LinkedBlockingQueue<Event>();
                try (Socket responsive = client.register(received::add)) {
                    var reply = core.requestInteraction("text", "still responsive");
                    Event event = received.poll(15, TimeUnit.SECONDS);
                    assertNotNull(event);
                    assertEquals("still responsive", event.value());
                    client.reply(event.id(), "yes");
                    assertEquals("yes", reply.get(5, TimeUnit.SECONDS));
                }
            } finally { server.close(); serving.join(5000); }
        }
    }
    private Process startCore(int port) throws IOException {
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        return new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Descoria.home=" + home, "-cp", classpath, Main.class.getName(), Integer.toString(port))
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    }
    private static void stop(Process process) throws InterruptedException {
        if (process != null && process.isAlive()) {
            process.destroy();
            if (!process.waitFor(10, TimeUnit.SECONDS)) { process.destroyForcibly(); process.waitFor(); }
        }
    }
    private static void awaitCore(CoreClient client, Process process) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(25).toNanos();
        while (System.nanoTime() < deadline) {
            if (!process.isAlive()) fail("Core exited: " + process.exitValue());
            try { request(client, "operations", null, null); return; }
            catch (IOException ignored) { Thread.sleep(100); }
        }
        fail("Core did not start");
    }
    private static Response request(CoreClient client, String action, String operation, Object value) throws IOException {
        Response response = client.request(new Request(action, operation, null, value));
        assertTrue(response.success(), response.error());
        return response;
    }
    private static Map<?, ?> awaitExecution(CoreClient client, String id) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (System.nanoTime() < deadline) {
            Response response = client.request(new Request("execution", null, id, null));
            assertTrue(response.success(), response.error());
            Map<?, ?> value = (Map<?, ?>) response.value();
            if (!"running".equals(value.get("state"))) {
                assertEquals("completed", value.get("state"), String.valueOf(value.get("error")));
                return value;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Execution did not complete");
    }
}
