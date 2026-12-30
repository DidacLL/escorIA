package escoria.core;

import escoria.operations.document.DocumentTextExtract;
import escoria.toolkit.DesktopSelection;
import escoria.routines.document.DocumentRecognizeRoutine;
import escoria.protocol.CoreClient;
import escoria.protocol.DeclaredEventDTO;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import escoria.protocol.TriggerDTO;
import escoria.protocol.TriggerTypeDTO;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreTriggersTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    @TempDir
    Path tempDir;

    private Core core;
    private CoreClient client;

    public static class VoidEchoOp extends Operation<Void, String> {
        public VoidEchoOp(Core core) {
            super(core);
        }

        @Override
        protected String execute(Void input, Consumer<String> output) {
            return "void-ok";
        }
    }

    public static class SingleFieldOp extends Operation<SingleFieldOp.Input, String> {
        public record Input(String filePath) {}

        public SingleFieldOp(Core core) {
            super(core);
        }

        @Override
        protected String execute(Input input, Consumer<String> output) {
            return input == null ? null : input.filePath();
        }
    }

    public static class BlockingOp extends Operation<Void, String> {
        static volatile java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);
        static volatile java.util.concurrent.atomic.AtomicInteger executions = new java.util.concurrent.atomic.AtomicInteger();

        public BlockingOp(Core core) {
            super(core);
        }

        @Override
        protected String execute(Void input, Consumer<String> output) {
            executions.incrementAndGet();
            started.countDown();
            try {
                Thread.sleep(30_000);
                return "completed";
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return "stopped";
            }
        }
    }

    public static class OriginOp extends Operation<DesktopSelection.Origin, String> {
        public OriginOp(Core core) { super(core); }

        @Override
        protected String execute(DesktopSelection.Origin origin, Consumer<String> output) {
            return origin == null ? "unavailable" : origin.windowTitle();
        }
    }

    public static class TextInputOp extends Operation<String, String> {
        public TextInputOp(Core core) {
            super(core);
        }

        @Override
        protected String execute(String input, Consumer<String> output) {
            return input;
        }
    }

    public static class MergeOp extends Operation<MergeOp.Input, MergeOp.Result> {
        public record Input(String source, int priority, boolean urgent, String note) {}
        public record Result(String source, int priority, boolean urgent, String note) {}

        public MergeOp(Core core) {
            super(core);
        }

        @Override
        protected Result execute(Input input, Consumer<Result> output) {
            if (input == null) {
                return new Result(null, 0, false, null);
            }
            return new Result(input.source(), input.priority(), input.urgent(), input.note());
        }
    }

    @BeforeEach
    void setUp() throws IOException {
        core = new Core(tempDir);
        core.start();
        client = new CoreClient();
        client.connect(core.getSocketPath());
    }

    @AfterEach
    void tearDown() throws IOException {
        if (client != null) {
            client.disconnect();
        }
        if (core != null) {
            core.stop();
        }
    }

    @Test
    void replacesDocumentInboxAndDiscoversTriggerTypes() throws IOException {
        assertThrows(ClassNotFoundException.class,
            () -> Class.forName("escoria.application.DocumentInbox"));

        var coreTypes = core.getTriggerTypes();
        assertTrue(coreTypes.containsKey(DirectoryTrigger.class.getName()));
        assertTrue(coreTypes.containsKey(EventTrigger.class.getName()));
        assertFalse(coreTypes.keySet().stream().anyMatch(name -> name.contains("DocumentInbox")));

        List<TriggerTypeDTO> wireTypes = client.getTriggerTypes();
        assertTrue(wireTypes.stream().anyMatch(t -> DirectoryTrigger.class.getName().equals(t.className())));
        assertTrue(wireTypes.stream().anyMatch(t -> EventTrigger.class.getName().equals(t.className())));
        assertFalse(wireTypes.stream().anyMatch(t -> t.className().contains("DocumentInbox")));
    }

    @Test
    void directoryTriggerWatchesExtensionFilterAdaptsInputAndCleansUpWatcher() throws Exception {
        assertFalse(core.getDirectoryWatcher().isWatching());
        assertFalse(isWatcherThreadAlive());

        Path stagingDir = tempDir.resolve("staging");
        Files.createDirectories(stagingDir);

        TriggerDTO created = client.createTrigger(
            DirectoryTrigger.class.getName(),
            "doc-inbox",
            DocumentTextExtract.class.getName(),
            new DocumentTextExtract.Input(""),
            new DirectoryTrigger.Config("watched", List.of("DOCX")),
            false
        );
        assertFalse(created.enabled());
        assertFalse(core.getDirectoryWatcher().isWatching());
        assertFalse(isWatcherThreadAlive());

        Path watchedDir = tempDir.resolve("watched");
        Files.createDirectories(watchedDir);
        Files.writeString(watchedDir.resolve("disabled-ignored.docx"), "not-enabled");
        Thread.sleep(200);
        assertTrue(client.getSessionRunSummaries().isEmpty());

        TriggerDTO enabled = client.setTriggerEnabled(created.id(), true);
        assertTrue(enabled.enabled());
        assertTrue(core.getDirectoryWatcher().isWatching());
        assertTrue(isWatcherThreadAlive());

        // Non-matching extension must be ignored.
        Files.writeString(watchedDir.resolve("ignored.txt"), "skip");

        // Move a valid .docx atomically into the watched folder to exercise DocumentTextExtract + Input(String) adaptation.
        Path stagedDocx = stagingDir.resolve("note.docx");
        writeMinimalDocx(stagedDocx, "Triggered document text");
        Files.move(stagedDocx, watchedDir.resolve("note.docx"));

        RunDTO run = awaitRunByCaller(client, "doc-inbox");
        assertNull(run.exception());
        assertEquals("doc-inbox", run.callerId());
        assertEquals(DocumentTextExtract.class.getName(), run.operationClass());
        DocumentTextExtract.Result extracted = JSON.treeToValue(run.output(), DocumentTextExtract.Result.class);
        assertEquals(1, extracted.pages().size());
        assertTrue(extracted.pages().get(0).text().contains("Triggered document text"));
        assertEquals(1, client.getSessionRunSummaries().size());

        // Disabling the only DirectoryTrigger releases its registration; no new work is admitted.
        TriggerDTO disabled = client.setTriggerEnabled(created.id(), false);
        assertFalse(disabled.enabled());
        assertFalse(core.getDirectoryWatcher().isWatching());
        Files.writeString(watchedDir.resolve("disabled.docx"), "not an active arrival");
        Thread.sleep(100);
        assertEquals(1, client.getSessionRunSummaries().size());

        // Re-enabling starts watching again; deleting removes its registration.
        client.setTriggerEnabled(created.id(), true);
        assertTrue(core.getDirectoryWatcher().isWatching());
        client.deleteTrigger(created.id());
        assertFalse(core.getDirectoryWatcher().isWatching());

        // Also confirm Core.stop() shuts down an active DirectoryWatcher cleanly.
        client.createTrigger(
            DirectoryTrigger.class.getName(),
            "stop-cleanup",
            SingleFieldOp.class.getName(),
            null,
            new DirectoryTrigger.Config("watched-stop", List.of()),
            true
        );
        assertTrue(core.getDirectoryWatcher().isWatching());
        client.disconnect();
        core.stop();
        assertFalse(isWatcherThreadAlive());
    }

    @Test
    void directoryArrivalSuppliesNamedDocumentPathAndDirectTextInput() throws Exception {
        var config = new DirectoryTrigger.Config("compound-inbox", List.of("docx"));
        client.createTrigger(DirectoryTrigger.class.getName(), "recognize", DocumentRecognizeRoutine.class.getName(),
            new DocumentRecognizeRoutine.Input("stale-configured-path.docx", null), config, true);
        client.createTrigger(DirectoryTrigger.class.getName(), "scalar-path", TextInputOp.class.getName(),
            null, config, true);

        Path staged = tempDir.resolve("staged-recognize.docx");
        writeMinimalDocx(staged, "Document recognition from the directory source");
        Path arrived = tempDir.resolve("compound-inbox").resolve("native.docx");
        Files.move(staged, arrived);

        RunDTO recognized = awaitRunByCaller(client, "recognize");
        assertNull(recognized.exception());
        assertEquals(new DocumentRecognizeRoutine.Input(arrived.toString(), null),
            JSON.treeToValue(recognized.input(), DocumentRecognizeRoutine.Input.class));
        var extracted = JSON.treeToValue(recognized.output(), DocumentRecognizeRoutine.Result.class);
        assertTrue(extracted.pages().getFirst().text().contains("Document recognition from the directory source"));
        assertEquals(arrived.toString(), awaitRunByCaller(client, "scalar-path").output().asString());
    }

    @Test
    void eventTriggerSupportsVoidConfiguredEventOnlyAndMergedPartialJsonInputs() throws Exception {
        client.declareEvent("zeta.event", "Zeta event");
        client.declareEvent("alpha.event", "Alpha event");
        List<DeclaredEventDTO> declared = client.getDeclaredEvents();
        assertEquals(List.of("alpha.event", Core.EVENT_CORE_SHUTDOWN, Core.EVENT_CORE_STARTUP, "zeta.event"),
            declared.stream().map(DeclaredEventDTO::name).toList());

        // 1. Void operation
        client.createTrigger(
            EventTrigger.class.getName(),
            "void-trigger",
            VoidEchoOp.class.getName(),
            null,
            new EventTrigger.Config("alpha.event"),
            true
        );
        List<UUID> voidRuns = client.emitEvent("alpha.event", Map.of("ignored", 123));
        assertEquals(1, voidRuns.size());
        RunDTO voidRun = awaitRun(client, voidRuns.get(0));
        assertEquals("void-ok", JSON.treeToValue(voidRun.output(), String.class));

        // 2. Configured-only input (null event payload preserves configured defaults)
        TriggerDTO configuredTrigger = client.createTrigger(
            EventTrigger.class.getName(),
            "configured-merge",
            MergeOp.class.getName(),
            new MergeOp.Input("cfg-source", 7, true, "keep-note"),
            new EventTrigger.Config("merge.cfg"),
            true
        );
        List<UUID> cfgOnlyRuns = client.emitEvent("merge.cfg", null);
        assertEquals(1, cfgOnlyRuns.size());
        MergeOp.Result cfgOnlyOut = JSON.treeToValue(awaitRun(client, cfgOnlyRuns.get(0)).output(), MergeOp.Result.class);
        assertEquals(new MergeOp.Result("cfg-source", 7, true, "keep-note"), cfgOnlyOut);

        // 3. Configured + partial JSON object Map: omitted fields MUST preserve configured primitive/reference defaults!
        List<UUID> mergedRuns = client.emitEvent(
            "merge.cfg",
            Map.of("source", "event-source", "note", "updated-note")
        );
        assertEquals(1, mergedRuns.size());
        MergeOp.Result mergedOut = JSON.treeToValue(awaitRun(client, mergedRuns.get(0)).output(), MergeOp.Result.class);
        assertEquals(new MergeOp.Result("event-source", 7, true, "updated-note"), mergedOut);

        // 4. Event-only partial Map when configured input is null
        client.updateTrigger(
            configuredTrigger.id(),
            "event-only-merge",
            MergeOp.class.getName(),
            null,
            new EventTrigger.Config("merge.cfg"),
            true
        );
        List<UUID> eventOnlyRuns = client.emitEvent("merge.cfg", Map.of("source", "only-evt"));
        MergeOp.Result eventOnlyOut = JSON.treeToValue(awaitRun(client, eventOnlyRuns.get(0)).output(), MergeOp.Result.class);
        assertEquals(new MergeOp.Result("only-evt", 0, false, null), eventOnlyOut);

        // 5. Event-only scalar adaptation into 1-component record Input(String)
        client.createTrigger(
            EventTrigger.class.getName(),
            "single-field",
            SingleFieldOp.class.getName(),
            null,
            new EventTrigger.Config("zeta.event"),
            true
        );
        List<UUID> scalarRuns = client.emitEvent("zeta.event", "payload-path.txt");
        assertEquals(1, scalarRuns.size());
        assertEquals("payload-path.txt",
            JSON.treeToValue(awaitRun(client, scalarRuns.get(0)).output(), String.class));
    }

    @Test
    void rejectsAmbiguousScalarBindingsAndPreservesExplicitNamedFields() throws Exception {
        var configured = new MergeOp.Input("", 7, true, "");
        client.createTrigger(EventTrigger.class.getName(), "ambiguous", MergeOp.class.getName(),
            configured, new EventTrigger.Config("ambiguous.event"), true);

        assertTrue(core.emitEvent("ambiguous.event", "event-text").isEmpty());
        assertTrue(client.emitEvent("ambiguous.event", "event-text").isEmpty());
        assertTrue(client.getSessionRunSummaries().isEmpty());

        var named = client.emitEvent("ambiguous.event", Map.of("source", "event-text"));
        assertEquals(1, named.size());
        assertEquals(new MergeOp.Result("event-text", 7, true, ""),
            JSON.treeToValue(awaitRun(client, named.getFirst()).output(), MergeOp.Result.class));

        // An explicitly typed Java record includes its actual primitive and null reference values.
        var complete = core.emitEvent("ambiguous.event", new MergeOp.Input("typed", 0, false, null));
        assertEquals(1, complete.size());
        assertEquals(new MergeOp.Result("typed", 0, false, null),
            JSON.treeToValue(awaitRun(client, complete.getFirst()).output(), MergeOp.Result.class));
    }

    @Test
    void liveLifecycleUpdateRollbackDeleteAndRestartPersistence() throws Exception {
        Path regularFile = tempDir.resolve("not-a-directory.txt");
        Files.writeString(regularFile, "file");

        // Creating an enabled DirectoryTrigger on a regular file must fail and leave zero persisted Triggers.
        assertThrows(IllegalStateException.class, () -> client.createTrigger(
            DirectoryTrigger.class.getName(),
            "invalid-dir",
            SingleFieldOp.class.getName(),
            null,
            new DirectoryTrigger.Config(regularFile.toString(), List.of()),
            true
        ));
        assertTrue(client.getTriggers().isEmpty());

        client.declareEvent("persist.event", "Persisted event");

        TriggerDTO dirTrigger = client.createTrigger(
            DirectoryTrigger.class.getName(),
            "persisted-dir",
            SingleFieldOp.class.getName(),
            null,
            new DirectoryTrigger.Config("dropzone", List.of(".txt")),
            true
        );
        TriggerDTO evtTrigger = client.createTrigger(
            EventTrigger.class.getName(),
            "persisted-evt",
            MergeOp.class.getName(),
            new MergeOp.Input("persisted", 9, true, "init"),
            new EventTrigger.Config("persist.event"),
            true
        );

        // Invalid update on DirectoryTrigger must roll back both memory and SQLite state.
        assertThrows(IllegalStateException.class, () -> client.updateTrigger(
            dirTrigger.id(),
            "broken-dir",
            SingleFieldOp.class.getName(),
            null,
            new DirectoryTrigger.Config(regularFile.toString(), List.of()),
            true
        ));
        TriggerDTO rolledBack = client.getTriggers().stream()
            .filter(t -> t.id().equals(dirTrigger.id()))
            .findFirst().orElseThrow();
        assertEquals("persisted-dir", rolledBack.name());
        assertTrue(rolledBack.enabled());

        // Valid update on EventTrigger persists cleanly.
        client.updateTrigger(
            evtTrigger.id(),
            "persisted-evt-v2",
            MergeOp.class.getName(),
            new MergeOp.Input("persisted-v2", 11, true, "v2"),
            new EventTrigger.Config("persist.event"),
            true
        );

        // Restart Core on the same tempDir and reconnect on the new ephemeral port.
        client.disconnect();
        core.stop();
        assertFalse(isWatcherThreadAlive());

        core = new Core(tempDir);
        core.start();
        client = new CoreClient();
        client.connect(core.getSocketPath());

        assertTrue(client.getDeclaredEvents().contains(new DeclaredEventDTO("persist.event", "Persisted event")));
        List<TriggerDTO> reloaded = client.getTriggers();
        assertEquals(2, reloaded.size());
        assertTrue(core.getDirectoryWatcher().isWatching());

        // Fire persisted EventTrigger after restart.
        List<UUID> postRestartRuns = client.emitEvent("persist.event", Map.of("note", "after-restart"));
        assertEquals(1, postRestartRuns.size());
        MergeOp.Result postOut = JSON.treeToValue(awaitRun(client, postRestartRuns.get(0)).output(), MergeOp.Result.class);
        assertEquals(new MergeOp.Result("persisted-v2", 11, true, "after-restart"), postOut);

        // Fire persisted DirectoryTrigger after restart.
        Path dropzone = tempDir.resolve("dropzone");
        Path incoming = dropzone.resolve("hello.txt");
        Files.writeString(incoming, "hello");
        RunDTO dirRun = awaitRunByCaller(client, "persisted-dir");
        assertEquals(incoming.toAbsolutePath().normalize().toString(),
            JSON.treeToValue(dirRun.output(), String.class));

        // Delete one Trigger and confirm deletion persists across another restart.
        client.deleteTrigger(dirTrigger.id());
        assertFalse(core.getDirectoryWatcher().isWatching());

        client.disconnect();
        core.stop();
        core = new Core(tempDir);
        core.start();
        client = new CoreClient();
        client.connect(core.getSocketPath());

        List<TriggerDTO> afterDelete = client.getTriggers();
        assertEquals(1, afterDelete.size());
        assertEquals(evtTrigger.id(), afterDelete.get(0).id());
        assertEquals("persisted-evt-v2", afterDelete.get(0).name());
        assertFalse(core.getDirectoryWatcher().isWatching());
    }

    @Test
    void contextualHotkeyPassesObservedOriginAndAllowsUnavailableWindow() throws Exception {
        var trigger = new HotkeyTrigger(core, UUID.randomUUID(), "context-hotkey", OriginOp.class,
            null, true, new HotkeyTrigger.Config("Ctrl+Alt+F9", false));
        var origin = new DesktopSelection.Origin(37, 45, "Original window", "editor");
        trigger.onPressed(origin);
        var first = core.getRunExecutor().getSessionSummaries().getFirst().id();
        assertEquals("Original window", JSON.treeToValue(awaitRun(client, first).output(), String.class));

        trigger.onPressed(null);
        var second = core.getRunExecutor().getSessionSummaries().stream()
            .filter(summary -> !summary.id().equals(first)).findFirst().orElseThrow().id();
        assertEquals("unavailable", JSON.treeToValue(awaitRun(client, second).output(), String.class));
    }

    @Test
    void disablingAndReenablingToggleHotkeyRetainsActiveRunId() throws Exception {
        BlockingOp.started = new java.util.concurrent.CountDownLatch(1);
        BlockingOp.executions.set(0);

        var trigger = new HotkeyTrigger(
            core,
            UUID.randomUUID(),
            "toggle-retention",
            BlockingOp.class,
            null,
            true,
            new HotkeyTrigger.Config("Ctrl+Alt+F9", true)
        );

        // First press starts the continuous Run.
        trigger.onPressed(null);
        assertTrue(BlockingOp.started.await(5, TimeUnit.SECONDS));
        assertEquals(1, BlockingOp.executions.get());
        UUID firstRunId = core.getRunExecutor().getSessionSummaries().stream()
            .filter(summary -> BlockingOp.class.getName().equals(summary.operationClass()))
            .map(RunSummary::id)
            .findFirst()
            .orElseThrow();

        // Disabling and re-enabling the binding does not stop or forget the active Run.
        trigger.onDisable();
        assertNull(core.getRun(firstRunId).getFinishedAt());

        // Pressing again after re-enabling stops the original Run instead of starting a second one.
        trigger.onPressed(null);
        RunDTO finished = awaitRun(client, firstRunId);
        assertNotNull(finished.finishedAt());
        assertEquals("stopped", JSON.treeToValue(finished.output(), String.class));
        assertEquals(1, BlockingOp.executions.get());
    }

    @Test
    void installedExplorerContextMenuCommandPropagatesApplicationRoot() {
        UUID triggerId = UUID.randomUUID();
        Path launcher = tempDir.resolve("escorIA.exe");
        Path customRoot = tempDir.resolve("custom-root");
        String command = WindowsContextMenuRegistry.buildCommand(launcher, customRoot, triggerId, "%1");
        assertTrue(command.contains("--root \"" + customRoot.toAbsolutePath().normalize() + "\""), command);
        assertTrue(command.contains("--fire-trigger " + triggerId + " \"%1\""), command);
    }

    private static void writeMinimalDocx(Path target, String text) throws IOException {
        try (var doc = new XWPFDocument();
             OutputStream out = Files.newOutputStream(target)) {
            doc.createParagraph().createRun().setText(text);
            doc.write(out);
        }
    }

    private static boolean isWatcherThreadAlive() {
        return Thread.getAllStackTraces().keySet().stream()
            .anyMatch(t -> "directory-trigger-watcher".equals(t.getName()) && t.isAlive());
    }

    private static RunDTO awaitRun(CoreClient client, UUID runId) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            RunDTO dto = client.getRun(runId);
            if (dto != null && dto.finishedAt() != null) {
                return dto;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Timed out waiting for Run " + runId);
    }

    private static RunDTO awaitRunByCaller(CoreClient client, String callerId)
        throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            for (RunSummary summary : client.getSessionRunSummaries()) {
                if (callerId.equals(summary.callerId()) && summary.finishedAt() != null) {
                    return client.getRun(summary.id());
                }
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for Run from caller " + callerId);
    }
}
