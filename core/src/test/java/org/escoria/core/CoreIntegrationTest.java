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
            var id = core.run(new Operation<String, String>() {
                @Override public String execute(String input) { return new ArgsOnly("").execute(new FooOperation().execute(input)) + "!"; }
            }, "Ada");
            assertEquals("Hello Ada!", core.getResult(id));
            var constructed = core.run(new ArgsOnly("Prefix: "), "Ada");
            assertEquals("Prefix: Ada", core.getResult(constructed));
            assertTrue(core.operationClasses().contains(ArgsOnly.class));
            assertEquals(FooOperation.class.getName(), core.createOperation(FooOperation.class.getName()).getClass().getName());
        }
    }

    /** An Operation requests text through the Core, independently of the frontend lifetime. */
    public static final class AskOperation extends Operation<String, String> {
        @Override public String execute(String input) { return Toolkit.requestText(input).join(); }
    }
    public static final class ArgsOnly extends Operation<String, String> {
        private final String prefix;
        public ArgsOnly(String prefix) { this.prefix = prefix; }
        @Override public String execute(String input) { return prefix + input; }
    }

    @Test void independentClientAuthorsAndRunsRoutinesAndReceivesInteractions() throws Exception {
        int port;
        try (ServerSocket free = new ServerSocket(0)) { port = free.getLocalPort(); }
        Process process = startCore(port);
        CoreClient client = new CoreClient(port);
        try {
            awaitCore(client, process);
            List<?> operations = (List<?>) request(client, "operations", null, null).value();
            assertTrue(operations.stream().map(Object::toString).anyMatch(s -> s.contains(FooOperation.class.getName()) && s.contains("greeting")));
            assertTrue(String.valueOf(request(client, "documentation", "org.escoria.toolkit.Toolkit", null).value()).contains("requestText"));
            assertTrue(operations.stream().map(Object::toString).anyMatch(s -> s.contains(ArgsOnly.class.getName())));
            Path localFile = home.resolve("client-referenced.txt");
            java.nio.file.Files.writeString(localFile, "read directly in Core");
            String localId = (String) request(client, "execute", ReadLocalFileOperation.class.getName(), localFile).value();
            assertEquals("read directly in Core", awaitExecution(client, localId).get("result"));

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
            Routine resumable = new Routine("example.Resumable", "String", "String", List.of(),
                    "return org.escoria.toolkit.Toolkit.requestText(input).join();", true);
            request(client, "saveRoutine", null, resumable);
            assertEquals(resumable, client.convert(request(client, "routine", resumable.className(), null).value(), Routine.class));
            assertEquals(true, ((Map<?, ?>) request(client, "compileRoutine", resumable.className(), null).value()).get("compiled"));
            assertEquals(List.of(resumable.className(), fixed.className()), request(client, "routines", null, null).value());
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
                    List<?> activity = (List<?>) request(client, "runIds", null, null).value();
                    assertTrue(activity.contains(id));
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
            var authoredEvents = new LinkedBlockingQueue<Event>();
            try (Socket frontend = client.register(authoredEvents::add)) {
                String authoredId = (String) request(client, "execute", "example.Resumable", "authored question").value();
                Event question = authoredEvents.poll(10, TimeUnit.SECONDS);
                assertNotNull(question);
                Map<?, ?> authoredRun = (Map<?, ?>) client.request(new Request("run", null, authoredId, null)).value();
                client.reply(question.id(), "authored answer");
                assertEquals("authored answer", awaitExecution(client, authoredId).get("result"));
            }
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
    /** A completed constituent leaves a visible side effect so replay can be distinguished from reuse. */
    public static final class CountOperation extends Operation<String, String> {
        @Override public String execute(String input) {
            try {
                var path = Path.of(System.getProperty("escoria.home"), "count.txt");
                int count = java.nio.file.Files.exists(path) ? Integer.parseInt(java.nio.file.Files.readString(path)) : 0;
                java.nio.file.Files.writeString(path, Integer.toString(count + 1));
                return "counted " + input;
            } catch (IOException ex) { throw new java.io.UncheckedIOException(ex); }
        }
    }
    public static final class ResumeRoutine extends Operation<String, String> {
        public ResumeRoutine() { resumable = true; }
        @Override public String execute(String input) {
            Core core = Core.current();
            String result = (String) core.getResult(core.run(new CountOperation(), input));
            return result + ": " + Toolkit.requestText("continue?").join();
        }
    }
    public static final class NullOperation extends Operation<String, String> {
        @Override public String execute(String input) { return null; }
    }
    public static final class FailureOperation extends Operation<String, String> {
        @Override public String execute(String input) { throw new IllegalStateException("expected failure"); }
    }

    @Test void resumesRootAndReusesConstituentAfterActualCoreRestart() throws Exception {
        int port;
        try (ServerSocket free = new ServerSocket(0)) { port = free.getLocalPort(); }
        CoreClient client = new CoreClient(port);
        Process process = startCore(port);
        try {
            awaitCore(client, process);
            var events = new LinkedBlockingQueue<Event>();
            String root;
            String child;
            String nullId;
            String failureId;
            String interruptedId;
            try (Socket frontend = client.register(events::add)) {
                root = (String) request(client, "execute", ResumeRoutine.class.getName(), "Ada").value();
                Event question = events.poll(15, TimeUnit.SECONDS);
                assertNotNull(question);
                assertEquals(root, question.runId());
                List<?> ids = (List<?>) request(client, "runIds", null, null).value();
                child = ids.stream().map(Object::toString).filter(id -> !id.equals(root)).findFirst().orElseThrow();
                Map<?, ?> childRun = (Map<?, ?>) client.request(new Request("run", null, child, null)).value();
                assertEquals(root, childRun.get("parentId"));
                assertEquals("completed", childRun.get("state"));
                nullId = (String) request(client, "execute", NullOperation.class.getName(), "x").value();
                awaitExecution(client, nullId);
                failureId = (String) request(client, "execute", FailureOperation.class.getName(), "x").value();
                long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
                while (System.nanoTime() < deadline) {
                    Map<?, ?> failed = (Map<?, ?>) client.request(new Request("run", null, failureId, null)).value();
                    if ("failed".equals(failed.get("state"))) break;
                    Thread.sleep(25);
                }
                interruptedId = (String) request(client, "execute", AskOperation.class.getName(), "not resumable").value();
                Event otherQuestion = events.poll(10, TimeUnit.SECONDS);
                assertNotNull(otherQuestion);
                assertEquals(interruptedId, otherQuestion.runId());
                assertEquals("1", java.nio.file.Files.readString(home.resolve("count.txt")));
                waitForRecordingBeforeForcedStop(client);
                waitForRunRecordBeforeForcedStop(interruptedId, "running");
                waitForRunRecordBeforeForcedStop(nullId, "completed");
                waitForRunRecordBeforeForcedStop(failureId, "failed");
                process.destroyForcibly();
                assertTrue(process.waitFor(10, TimeUnit.SECONDS));
            }
            process = startCore(port);
            awaitCore(client, process);
            var restartedEvents = new LinkedBlockingQueue<Event>();
            try (Socket frontend = client.register(restartedEvents::add)) {
                Event question = restartedEvents.poll(15, TimeUnit.SECONDS);
                assertNotNull(question);
                assertEquals(root, question.runId());
                client.reply(question.id(), "yes");
                assertEquals("counted Ada: yes", awaitExecution(client, root).get("result"));
                assertEquals("1", java.nio.file.Files.readString(home.resolve("count.txt")));
                assertEquals("counted Ada", client.request(new Request("result", null, child, null)).value());
                Response nullResult = client.request(new Request("result", null, nullId, null));
                assertFalse(nullResult.success());
                Map<?, ?> interrupted = (Map<?, ?>) client.request(new Request("run", null, interruptedId, null)).value();
                assertEquals("interrupted", interrupted.get("state"));
                assertFalse(client.request(new Request("result", null, interruptedId, null)).success());
                Response failedResult = client.request(new Request("result", null, failureId, null));
                assertFalse(failedResult.success());
                assertTrue(failedResult.error().contains("expected failure"));
                List<?> ids = (List<?>) request(client, "runIds", null, null).value();
                assertTrue(ids.contains(root));
                assertTrue(ids.contains(child));
            }
        } finally { stop(process); }
    }
    public static final class UnretainedOperation extends Operation<String, Object> {
        @Override public Object execute(String input) { return new Object(); }
    }

    public static final class PlainValue {
        public String text;
        public PlainValue() {}
        public PlainValue(String text) { this.text = text; }
    }
    public static final class PlainOperation extends Operation<String, PlainValue> {
        @Override public PlainValue execute(String input) { return new PlainValue(input); }
    }
    public static final class LossyValue {
        public String name = "value";
        @com.fasterxml.jackson.annotation.JsonIgnore public String hidden = "default";
    }
    public static final class LossyOperation extends Operation<String, LossyValue> {
        @Override public LossyValue execute(String input) {
            LossyValue value = new LossyValue();
            value.hidden = "different";
            return value;
        }
    }

    @Test void reportsUnavailableRetainedValues() throws Exception {
        Path classes = home.resolve("target/classes"), routines = home.resolve("routines");
        java.util.UUID unavailable;
        java.util.UUID completed;
        java.util.UUID lossy;
        java.util.UUID plain;
        try (Core core = new Core(classes, routines)) {
            var op_unavailable = new UnretainedOperation(); op_unavailable.resumable = true;
            unavailable = core.run(op_unavailable, "x");
            assertNotNull(core.getResult(unavailable));
            var op_lossy = new LossyOperation(); op_lossy.resumable = true;
            lossy = core.run(op_lossy, "x");
            assertEquals("different", ((LossyValue) core.getResult(lossy)).hidden);
            var op_plain = new PlainOperation(); op_plain.resumable = true;
            plain = core.run(op_plain, "ordinary DTO");
            assertEquals("ordinary DTO", ((PlainValue) core.getResult(plain)).text);
            var op_completed = new FooOperation(); op_completed.resumable = true;
            completed = core.run(op_completed, "Ada");
            assertEquals("Hello Ada", core.getResult(completed));
        }
        try (Core core = new Core(classes, routines)) {
            assertFalse(core.getRun(unavailable).resultAvailable());
            assertEquals("different", ((LossyValue) core.getResult(lossy)).hidden);
            assertEquals("ordinary DTO", ((PlainValue) core.getResult(plain)).text);
            assertThrows(java.util.concurrent.CompletionException.class, () -> core.getResult(unavailable));
            assertEquals("Hello Ada", core.getResult(completed));
        }
        try (Core core = new Core(classes, routines)) {
            assertTrue(core.getRunIds().contains(unavailable));
            assertEquals("Hello Ada", core.getResult(completed));
        }
    }
    public static final class WaitCountOperation extends Operation<String, String> {
        @Override public String execute(String input) {
            String result = new CountOperation().execute(input);
            return result + ": " + Toolkit.requestText("waiting child").join();
        }
    }
    public static final class InterruptChildRoutine extends Operation<String, String> {
        public InterruptChildRoutine() { resumable = true; }
        @Override public String execute(String input) {
            Core core = Core.current();
            return (String) core.getResult(core.run(new WaitCountOperation(), input));
        }
    }

    @Test void resumesInterruptedConstituentWithItsOriginalId() throws Exception {
        int port;
        try (ServerSocket free = new ServerSocket(0)) { port = free.getLocalPort(); }
        CoreClient client = new CoreClient(port);
        Process process = startCore(port);
        try {
            awaitCore(client, process);
            var first = new LinkedBlockingQueue<Event>();
            String root;
            String child;
            try (Socket frontend = client.register(first::add)) {
                root = (String) request(client, "execute", InterruptChildRoutine.class.getName(), "Ada").value();
                Event question = first.poll(15, TimeUnit.SECONDS);
                assertNotNull(question);
                child = question.runId();
                assertNotEquals(root, child);
                waitForRecordingBeforeForcedStop(client);
                process.destroyForcibly();
                assertTrue(process.waitFor(10, TimeUnit.SECONDS));
            }
            process = startCore(port);
            awaitCore(client, process);
            var second = new LinkedBlockingQueue<Event>();
            try (Socket frontend = client.register(second::add)) {
                Event question = second.poll(15, TimeUnit.SECONDS);
                assertNotNull(question);
                assertEquals(child, question.runId());
                client.reply(question.id(), "yes");
                assertEquals("counted Ada: yes", awaitExecution(client, root).get("result"));
                assertEquals("2", java.nio.file.Files.readString(home.resolve("count.txt")));
                Map<?, ?> childRun = (Map<?, ?>) client.request(new Request("run", null, child, null)).value();
                assertEquals(root, childRun.get("parentId"));
            }
        } finally { stop(process); }
    }
    @Test void continuationUsesOperationAndConfiguredRunStorage() throws Exception {
        java.nio.file.Files.writeString(home.resolve("core.properties"), "runs.directory=custom-runs\n");
        int port;
        try (ServerSocket free = new ServerSocket(0)) { port = free.getLocalPort(); }
        CoreClient client = new CoreClient(port);
        Process process = startCore(port);
        try {
            awaitCore(client, process);
            String root;
            var first = new LinkedBlockingQueue<Event>();
            try (Socket frontend = client.register(first::add)) {
                root = (String) request(client, "execute", ResumeRoutine.class.getName(), "configured").value();
                assertNotNull(first.poll(15, TimeUnit.SECONDS));
                waitForRunRecordBeforeForcedStop(root, "running");
                assertTrue(java.nio.file.Files.exists(home.resolve("custom-runs").resolve(root + ".properties")));
                process.destroyForcibly();
                assertTrue(process.waitFor(10, TimeUnit.SECONDS));
            }
            process = startCore(port);
            awaitCore(client, process);
            var second = new LinkedBlockingQueue<Event>();
            try (Socket frontend = client.register(second::add)) {
                Event question = second.poll(15, TimeUnit.SECONDS);
                assertNotNull(question);
                assertEquals(root, question.runId());
                client.reply(question.id(), "configured answer");
                assertEquals("counted configured: configured answer", awaitExecution(client, root).get("result"));
            }
        } finally { stop(process); }
    }
    public static final class ImmutableListOperation extends Operation<String, List<String>> {
        @Override public List<String> execute(String input) { return List.of(input, "b"); }
    }
    public static final class MutableInput {
        public java.util.ArrayList<String> values = new java.util.ArrayList<>();
    }
    public static final class MutateOperation extends Operation<MutableInput, String> {
        @Override public String execute(MutableInput input) { input.values.add("after"); return "done"; }
    }
    public static final class GetterInput {
        public int counter;
        public int getNext() { return ++counter; }
    }
    public static final class GetterOperation extends Operation<GetterInput, Integer> {
        @Override public Integer execute(GetterInput input) { return input.counter; }
    }
    public static final class SlowOperation extends Operation<String, String> {
        static final java.util.concurrent.CountDownLatch STARTED = new java.util.concurrent.CountDownLatch(1);
        static final java.util.concurrent.CountDownLatch RELEASE = new java.util.concurrent.CountDownLatch(1);
        @Override public String execute(String input) {
            STARTED.countDown();
            try { RELEASE.await(); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            return input;
        }
    }

    @Test void concurrentRunsAndOwnerInteractionProceedIndependently() throws Exception {
        try (Core core = new Core(home.resolve("target/classes"), home.resolve("routines"))) {
            try {
                java.util.UUID slow = core.run(new SlowOperation(), "slow");
                assertTrue(SlowOperation.STARTED.await(10, TimeUnit.SECONDS));
                java.util.UUID fast = core.run(new FooOperation(), "Ada");
                assertEquals("Hello Ada", core.getResult(fast));
                var pending = core.requestInteraction("text", "question");
                var event = core.pendingInteractions().getFirst();
                core.reply(event.id(), "answer");
                assertEquals("answer", pending.get(5, TimeUnit.SECONDS));
                SlowOperation.RELEASE.countDown();
                assertEquals("slow", core.getResult(slow));
            } finally { SlowOperation.RELEASE.countDown(); }
        }
    }

    @Test void inputTrackingDoesNotInvokeGettersAndRunRemainsInspectable() throws Exception {
        Path classes = home.resolve("target/classes"), routines = home.resolve("routines");
        java.util.UUID id;
        try (Core core = new Core(classes, routines)) {
            var getterOperation = new GetterOperation(); getterOperation.resumable = true;
            assertEquals(0, core.getResult(core.run(getterOperation, new GetterInput())));
            MutableInput input = new MutableInput();
            input.values.add("before");
            var operation = new MutateOperation(); operation.resumable = true;
            id = core.run(operation, input);
            assertEquals("done", core.getResult(id));
            assertEquals(List.of("before", "after"), input.values);
            assertEquals("completed", core.getRun(id).state());
        }
        try (Core core = new Core(classes, routines)) {
            assertEquals("completed", core.getRun(id).state());
        }
    }

    @Test void immutableCollectionResultRemainsAvailableAfterRestart() throws Exception {
        Path classes = home.resolve("target/classes"), routines = home.resolve("routines");
        java.util.UUID id;
        try (Core core = new Core(classes, routines)) {
            var operation = new ImmutableListOperation(); operation.resumable = true;
            id = core.run(operation, "a");
            assertEquals(List.of("a", "b"), core.getResult(id));
        }
        try (Core core = new Core(classes, routines)) {
            assertEquals(List.of("a", "b"), core.getResult(id));
        }
    }
    public static final class CyclicInput implements java.io.Serializable {
        private static final long serialVersionUID = 1L;
        public CyclicInput next = this;
    }
    public static final class CyclicOperation extends Operation<CyclicInput, Boolean> {
        @Override public Boolean execute(CyclicInput input) { return input.next == input; }
    }

    @Test void cyclicInputDoesNotPreventTheOperationFromRunning() throws Exception {
        try (Core core = new Core(home.resolve("target/classes"), home.resolve("routines"))) {
            var id = core.run(new CyclicOperation(), new CyclicInput());
            assertEquals(true, core.getResult(id));
        }
    }
    public record NestedValue(PlainValue value) {}
    public static final class NestedOperation extends Operation<String, NestedValue> {
        @Override public NestedValue execute(String input) { return new NestedValue(new PlainValue(input)); }
    }

    @Test void nestedRecordResultRemainsAvailable() throws Exception {
        Path classes = home.resolve("target/classes"), routines = home.resolve("routines");
        java.util.UUID nested;
        try (Core core = new Core(classes, routines)) {
            var operation = new NestedOperation(); operation.resumable = true;
            nested = core.run(operation, "value");
            assertEquals("value", ((NestedValue) core.getResult(nested)).value().text);
        }
        try (Core core = new Core(classes, routines)) {
            assertEquals("value", ((NestedValue) core.getResult(nested)).value().text);
        }
    }
    public static final class FileReferenceOperation extends Operation<Path, Path> {
        @Override public Path execute(Path input) { return input; }
    }
    public static final class ReadLocalFileOperation extends Operation<Path, String> {
        @Override public String execute(Path input) {
            try { return java.nio.file.Files.readString(input); }
            catch (IOException ex) { throw new java.io.UncheckedIOException(ex); }
        }
    }

    @Test void localFileReferenceRemainsAReferenceAcrossRestart() throws Exception {
        Path classes = home.resolve("target/classes"), routines = home.resolve("routines");
        Path localFile = home.resolve("local-resource.txt");
        java.nio.file.Files.writeString(localFile, "local content owned by the Core environment");
        java.util.UUID id;
        try (Core core = new Core(classes, routines)) {
            var operation = new FileReferenceOperation(); operation.resumable = true;
            id = core.run(operation, localFile);
            assertEquals(localFile, core.getResult(id));

        }
        String record = java.nio.file.Files.readString(home.resolve("runs").resolve(id + ".properties"));
        assertFalse(record.contains("local content owned by the Core environment"));
        try (Core core = new Core(classes, routines)) {
            assertEquals(localFile, core.getResult(id));
            assertEquals("local content owned by the Core environment", core.getResult(core.run(new ReadLocalFileOperation(), localFile)));
        }
    }
    public static final class PathRoutine extends Operation<Path, Path> {
        public PathRoutine() { resumable = true; }
        @Override public Path execute(Path input) {
            Core core = Core.current();
            Path result = (Path) core.getResult(core.run(new FileReferenceOperation(), input));
            Toolkit.requestText("continue?").join();
            return result;
        }
    }

    @Test void localFileReferenceMatchesDuringContinuation() throws Exception {
        Path classes = home.resolve("target/classes"), routines = home.resolve("routines");
        Path localFile = home.resolve("local-resource.txt");
        java.nio.file.Files.writeString(localFile, "local resource");
        java.util.UUID id;
        try (Core first = new Core(classes, routines)) {
            id = first.run(new PathRoutine(), localFile);
            long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (first.pendingInteractions().isEmpty() && System.nanoTime() < deadline) Thread.sleep(25);
            assertFalse(first.pendingInteractions().isEmpty());
        }
        try (Core second = new Core(classes, routines)) {
            var questions = new LinkedBlockingQueue<Event>();
            second.addInteractionListener(questions::add);
            Event question = questions.poll(10, TimeUnit.SECONDS);
            assertNotNull(question);
            second.reply(question.id(), "yes");
            assertEquals(localFile, second.getResult(id));
        }
    }
    @Test void completedContinuationResultsRemainAvailable() throws Exception {
        Path classes = home.resolve("target/classes"), routines = home.resolve("routines");
        java.util.UUID retained;
        try (Core core = new Core(classes, routines)) {
            var operation = new FooOperation(); operation.resumable = true;
            retained = core.run(operation, "retained");
            assertEquals("Hello retained", core.getResult(retained));
        }
        java.util.UUID ordinary;
        try (Core core = new Core(classes, routines)) {
            assertEquals("Hello retained", core.getResult(retained));
            ordinary = core.run(new FooOperation(), "live");
            assertEquals("Hello live", core.getResult(ordinary));
        }
        try (Core core = new Core(classes, routines)) {
            assertEquals("Hello retained", core.getResult(retained));
            assertTrue(core.getRunIds().contains(ordinary));
            assertEquals("completed", core.getRun(ordinary).state());
            assertFalse(core.getRun(ordinary).resultAvailable());
        }
    }

    @Test void recordingFailureDoesNotChangeTheOperationResult() throws Exception {
        Path unavailable = home.resolve("not-a-directory");
        java.nio.file.Files.writeString(unavailable, "existing file");
        java.nio.file.Files.writeString(home.resolve("core.properties"),
                "runs.directory=not-a-directory\n");
        try (Core core = new Core(home.resolve("target/classes"), home.resolve("routines"))) {
            assertEquals("Hello Ada", core.getResult(core.run(new FooOperation(), "Ada")));
        }
    }
    @Test void allRunsRemainInspectable() throws Exception {
        Path classes = home.resolve("target/classes"), routines = home.resolve("routines");
        java.util.UUID ordinary;
        java.util.UUID resumable;
        try (Core core = new Core(classes, routines)) {
            var normal = new FooOperation();
            var continuing = new FooOperation();
            continuing.resumable = true;
            ordinary = core.run(normal, "ordinary");
            resumable = core.run(continuing, "continuing");
            assertEquals("Hello ordinary", core.getResult(ordinary));
            assertEquals("Hello continuing", core.getResult(resumable));
        }
        try (Core core = new Core(classes, routines)) {
            assertTrue(core.getRunIds().contains(ordinary));
            assertTrue(core.getRunIds().contains(resumable));
            assertEquals("completed", core.getRun(ordinary).state());
            assertFalse(core.getRun(ordinary).inputAvailable());
            assertFalse(core.getRun(ordinary).resultAvailable());
            assertEquals("completed", core.getRun(resumable).state());
        }
    }
    // Simulate a later forced stop after the background writes being tested have completed.
    private void waitForRecordingBeforeForcedStop(CoreClient client) throws Exception {
        List<?> ids = (List<?>) request(client, "runIds", null, null).value();
        for (Object value : ids) {
            String id = value.toString();
            Response response = client.request(new Request("run", null, id, null));
            assertTrue(response.success(), response.error());
            Map<?, ?> run = (Map<?, ?>) response.value();
            waitForRunRecordBeforeForcedStop(id, String.valueOf(run.get("state")));
        }
    }
    private void waitForRunRecordBeforeForcedStop(String id, String state) throws Exception {
        Path settings = home.resolve("core.properties");
        java.util.Properties config = new java.util.Properties();
        if (java.nio.file.Files.exists(settings)) try (var reader = java.nio.file.Files.newBufferedReader(settings)) { config.load(reader); }
        Path directory = Path.of(config.getProperty("runs.directory", home.resolve("runs").toString()));
        if (!directory.isAbsolute()) directory = home.resolve(directory);
        Path file = directory.resolve(id + ".properties");
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < deadline) {
            if (java.nio.file.Files.exists(file)) {
                java.util.Properties saved = new java.util.Properties();
                try (var reader = java.nio.file.Files.newBufferedReader(file)) { saved.load(reader); }
                if (state.equals(saved.getProperty("state"))) return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Run was not stored in state " + state + ": " + id);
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
            Response response = client.request(new Request("run", null, id, null));
            assertTrue(response.success(), response.error());
            Map<?, ?> value = (Map<?, ?>) response.value();
            if (!"running".equals(value.get("state"))) {
                assertEquals("completed", value.get("state"), String.valueOf(value.get("failure")));
                return value;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Execution did not complete");
    }
}
