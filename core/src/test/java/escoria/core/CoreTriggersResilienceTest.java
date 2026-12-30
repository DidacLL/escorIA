package escoria.core;

import escoria.operations.document.DocumentTextExtract;
import escoria.protocol.CoreClient;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("local")
class CoreTriggersResilienceTest {

    public static class IntInputOp extends Operation<Integer, Integer> {
        public IntInputOp(Core core) {
            super(core);
        }

        @Override
        protected Integer execute(Integer input, Consumer<Integer> output) {
            return input;
        }
    }

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    @TempDir
    Path tempDir;

    private Core core;
    private CoreClient client;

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
    void orphanedTriggersAndBrokenDirectoryOnRestartDoNotBreakStartupOrValidTriggers() throws Exception {
        var validEvt = client.createTrigger(
            EventTrigger.class.getName(),
            "valid-evt",
            CoreTriggersTest.MergeOp.class.getName(),
            new CoreTriggersTest.MergeOp.Input("ok", 5, true, "init"),
            new EventTrigger.Config("valid.evt"),
            true
        );
        var validDir = client.createTrigger(
            DirectoryTrigger.class.getName(),
            "valid-dir",
            CoreTriggersTest.SingleFieldOp.class.getName(),
            null,
            new DirectoryTrigger.Config("valid-watch", List.of("txt")),
            true
        );
        var brokenDir = client.createTrigger(
            DirectoryTrigger.class.getName(),
            "broken-on-restart",
            CoreTriggersTest.SingleFieldOp.class.getName(),
            null,
            new DirectoryTrigger.Config("will-become-file", List.of()),
            true
        );

        client.disconnect();
        core.stop();

        // Replace brokenDir's watched directory with a regular file while Core is offline.
        Path willBecomeFile = tempDir.resolve("will-become-file");
        Files.delete(willBecomeFile);
        Files.writeString(willBecomeFile, "not-a-directory");

        // Insert orphaned triggers referencing missing Operation and missing Trigger classes directly into SQLite.
        var ds = new SQLiteDataSource();
        ds.setUrl("jdbc:sqlite:" + tempDir.resolve("escoria.db").toAbsolutePath());
        try (Connection conn = ds.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                 "INSERT INTO triggers (id, trigger_class, name, operation_class, input, config, enabled) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, EventTrigger.class.getName());
            ps.setString(3, "orphan-missing-op");
            ps.setString(4, "escoria.operations.NonExistentOperation");
            ps.setString(5, "{\"x\":123}");
            ps.setString(6, "{\"eventName\":\"orphan.evt\"}");
            ps.setInt(7, 1);
            ps.executeUpdate();

            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, "escoria.core.NonExistentTrigger");
            ps.setString(3, "orphan-missing-trigger");
            ps.setString(4, CoreTriggersTest.SingleFieldOp.class.getName());
            ps.setString(5, "{\"filePath\":\"abc\"}");
            ps.setString(6, "{\"unknownField\":true}");
            ps.setInt(7, 1);
            ps.executeUpdate();
        }

        // Restart Core: must succeed despite orphaned rows and broken directory.
        core = new Core(tempDir);
        core.start();
        client = new CoreClient();
        client.connect(core.getSocketPath());

        var loaded = client.getTriggers();
        assertEquals(5, loaded.size());
        var orphanOperation = loaded.stream().filter(t -> t.name().equals("orphan-missing-op")).findFirst().orElseThrow();
        var orphanTrigger = loaded.stream().filter(t -> t.name().equals("orphan-missing-trigger")).findFirst().orElseThrow();
        assertFalse(orphanOperation.enabled());
        assertFalse(orphanTrigger.enabled());
        assertEquals("escoria.operations.NonExistentOperation", orphanOperation.operationClass());
        assertEquals(123, JSON.treeToValue(orphanOperation.input().get("x"), Integer.class));
        assertEquals("orphan.evt", orphanOperation.config().get("eventName").asString());
        assertTrue(client.emitEvent("orphan.evt", null).isEmpty());
        assertThrows(IllegalStateException.class, () -> client.setTriggerEnabled(orphanOperation.id(), true));
        assertFalse(client.setTriggerEnabled(orphanOperation.id(), false).enabled());

        // The owner can repair a binding to a missing Operation using the original configured ID.
        var repaired = client.updateTrigger(orphanOperation.id(), "repaired", CoreTriggersTest.SingleFieldOp.class.getName(),
            null, new EventTrigger.Config("orphan.evt"), true);
        assertEquals(orphanOperation.id(), repaired.id());
        assertTrue(repaired.enabled());
        var repairedRuns = client.emitEvent("orphan.evt", "owner-input");
        assertEquals(1, repairedRuns.size());
        assertEquals("owner-input", awaitRun(repairedRuns.getFirst()).output().asString());

        // An unavailable Trigger implementation can still be removed without loading its class.
        client.deleteTrigger(orphanTrigger.id());
        assertTrue(client.getTriggers().stream().noneMatch(t -> t.id().equals(orphanTrigger.id())));
        var reloadedBroken = loaded.stream().filter(t -> t.id().equals(brokenDir.id())).findFirst().orElseThrow();
        assertFalse(reloadedBroken.enabled(), "Broken DirectoryTrigger should be disabled on restart failure");

        // Valid EventTrigger still fires.
        List<UUID> evtRuns = client.emitEvent("valid.evt", Map.of("note", "after-orphan"));
        assertEquals(1, evtRuns.size());
        var evtOut = awaitRun(evtRuns.get(0));
        assertEquals(new CoreTriggersTest.MergeOp.Result("ok", 5, true, "after-orphan"),
            JSON.treeToValue(evtOut.output(), CoreTriggersTest.MergeOp.Result.class));

        // Valid DirectoryTrigger still fires.
        Path incoming = tempDir.resolve("valid-watch").resolve("ping.txt");
        Files.writeString(incoming, "hello");
        var dirOut = awaitRunByCaller("valid-dir");
        assertEquals(incoming.toAbsolutePath().normalize().toString(),
            JSON.treeToValue(dirOut.output(), String.class));
        assertNotNull(validEvt);
        assertNotNull(validDir);

        client.disconnect();
        core.stop();
        core = new Core(tempDir);
        core.start();
        client = new CoreClient();
        client.connect(core.getSocketPath());
        assertTrue(client.getTriggers().stream().noneMatch(t -> t.id().equals(orphanTrigger.id())));
        var recoveredRepair = client.getTriggers().stream().filter(t -> t.id().equals(repaired.id())).findFirst().orElseThrow();
        assertEquals(repaired.operationClass(), recoveredRepair.operationClass());
        assertTrue(recoveredRepair.enabled());
        assertEquals(1, client.emitEvent("orphan.evt", "after-restart").size());
    }

    @Test
    void directoryWatcherSharedDirectoryAndDiskDeletionCleanup() throws Exception {
        assertFalse(core.getDirectoryWatcher().isWatching());
        assertFalse(isWatcherThreadAlive());

        // Two DirectoryTriggers sharing the exact same directory.
        var t1 = client.createTrigger(
            DirectoryTrigger.class.getName(),
            "shared-t1",
            CoreTriggersTest.SingleFieldOp.class.getName(),
            null,
            new DirectoryTrigger.Config("shared", List.of("txt")),
            true
        );
        var t2 = client.createTrigger(
            DirectoryTrigger.class.getName(),
            "shared-t2",
            CoreTriggersTest.SingleFieldOp.class.getName(),
            null,
            new DirectoryTrigger.Config("shared", List.of("txt")),
            true
        );
        assertTrue(core.getDirectoryWatcher().isWatching());
        assertTrue(isWatcherThreadAlive());

        Path shared = tempDir.resolve("shared");
        Files.writeString(shared.resolve("both.txt"), "1");
        awaitRunByCaller("shared-t1");
        awaitRunByCaller("shared-t2");

        // Disabling one leaves the other working on the shared WatchKey.
        client.setTriggerEnabled(t1.id(), false);
        assertTrue(core.getDirectoryWatcher().isWatching());
        assertTrue(isWatcherThreadAlive());

        Files.writeString(shared.resolve("only-t2.txt"), "2");
        awaitRunByCallerCount("shared-t2", 2);
        Thread.sleep(200);
        assertEquals(1, countFinishedRunsByCaller("shared-t1"));

        // Disabling the second removes its registration.
        client.setTriggerEnabled(t2.id(), false);
        assertFalse(core.getDirectoryWatcher().isWatching());

        long idleDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (isWatcherThreadAlive() && System.nanoTime() < idleDeadline) {
            Thread.sleep(25);
        }
        assertFalse(isWatcherThreadAlive(), "The idle watcher must release its service and thread");

        // Enable two triggers on two different directories, then delete one directory on disk.
        var ephemeral = client.createTrigger(
            DirectoryTrigger.class.getName(),
            "ephemeral-dir",
            CoreTriggersTest.SingleFieldOp.class.getName(),
            null,
            new DirectoryTrigger.Config("ephemeral", List.of()),
            true
        );
        var survivor = client.createTrigger(
            DirectoryTrigger.class.getName(),
            "survivor-dir",
            CoreTriggersTest.SingleFieldOp.class.getName(),
            null,
            new DirectoryTrigger.Config("survivor", List.of()),
            true
        );
        assertTrue(isWatcherThreadAlive());

        Path ephemeralPath = tempDir.resolve("ephemeral");
        Files.delete(ephemeralPath);
        // Wait briefly for OS WatchKey invalidation.
        Thread.sleep(300);

        // Surviving watcher must still work and not crash/spin.
        assertTrue(isWatcherThreadAlive());
        Files.writeString(tempDir.resolve("survivor").resolve("alive.txt"), "ok");
        awaitRunByCaller("survivor-dir");

        // Deleting survivor leaves only ephemeral (whose dir was deleted on disk);
        // disable/delete ephemeral and verify no directory registrations remain.
        client.deleteTrigger(survivor.id());
        client.deleteTrigger(ephemeral.id());
        assertFalse(core.getDirectoryWatcher().isWatching());

        // Now test deleting the ONLY watched directory while enabled.
        var solo = client.createTrigger(
            DirectoryTrigger.class.getName(),
            "solo-ephemeral",
            CoreTriggersTest.SingleFieldOp.class.getName(),
            null,
            new DirectoryTrigger.Config("solo-ephemeral", List.of()),
            true
        );
        assertTrue(isWatcherThreadAlive());
        Files.delete(tempDir.resolve("solo-ephemeral"));

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline && core.getDirectoryWatcher().isWatching()) {
            Thread.sleep(50);
        }
        assertFalse(core.getDirectoryWatcher().isWatching());

        // The persisted configuration reports loss of the source; enabling it restores the watch.
        while (client.getTriggers().stream().anyMatch(t -> t.id().equals(solo.id()) && t.enabled())
                && System.nanoTime() < deadline) {
            Thread.sleep(25);
        }
        assertFalse(client.getTriggers().stream().filter(t -> t.id().equals(solo.id()))
            .findFirst().orElseThrow().enabled());
        client.setTriggerEnabled(solo.id(), true);
        Files.writeString(tempDir.resolve("solo-ephemeral/restored.txt"), "restored");
        assertNull(awaitRunByCaller("solo-ephemeral").exception());
        client.deleteTrigger(solo.id());
    }

    @Test
    void partialJsonMergeDistinguishesOmittedAndNullFromExplicitZeroFalseAndConcurrencyDoesNotDeadlock()
        throws Exception {
        var evt = client.createTrigger(
            EventTrigger.class.getName(),
            "merge-probe",
            CoreTriggersTest.MergeOp.class.getName(),
            new CoreTriggersTest.MergeOp.Input("cfg", 42, true, "keep"),
            new EventTrigger.Config("merge.probe"),
            true
        );

        // Omitted primitives preserve configured values.
        var r1 = client.emitEvent("merge.probe", Map.of("source", "evt-only-src"));
        assertEquals(new CoreTriggersTest.MergeOp.Result("evt-only-src", 42, true, "keep"),
            JSON.treeToValue(awaitRun(r1.get(0)).output(), CoreTriggersTest.MergeOp.Result.class));

        // Explicit JSON null on primitive fields also preserves configured values.
        var nullMap = new java.util.HashMap<String, Object>();
        nullMap.put("source", "evt-null-prims");
        nullMap.put("priority", null);
        nullMap.put("urgent", null);
        var r2 = client.emitEvent("merge.probe", nullMap);
        assertEquals(new CoreTriggersTest.MergeOp.Result("evt-null-prims", 42, true, "keep"),
            JSON.treeToValue(awaitRun(r2.get(0)).output(), CoreTriggersTest.MergeOp.Result.class));

        // Explicit 0 and false override configured non-zero/true values.
        var r3 = client.emitEvent("merge.probe", Map.of("priority", 0, "urgent", false));
        assertEquals(new CoreTriggersTest.MergeOp.Result("cfg", 0, false, "keep"),
            JSON.treeToValue(awaitRun(r3.get(0)).output(), CoreTriggersTest.MergeOp.Result.class));

        // Concurrency stress: repeat emitEvent + setTriggerEnabled + updateTrigger + Core.stop() across 5 rounds
        for (int round = 0; round < 5; round++) {
            if (round > 0) {
                core = new Core(tempDir);
                core.start();
                client = new CoreClient();
                client.connect(core.getSocketPath());
            }
            AtomicBoolean stopping = new AtomicBoolean(false);
            CountDownLatch startGate = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(6);
            List<Future<?>> futures = new ArrayList<>();
            List<UUID> admittedRunIds = java.util.Collections.synchronizedList(new ArrayList<>());

            for (int t = 0; t < 4; t++) {
                int workerId = t;
                futures.add(pool.submit(() -> {
                    startGate.await();
                    for (int i = 0; i < 80 && !stopping.get(); i++) {
                        try {
                            admittedRunIds.addAll(
                                core.emitEvent("merge.probe", Map.of("note", "w" + workerId + "-" + i))
                            );
                        } catch (IllegalStateException closed) {
                            break;
                        }
                    }
                    return null;
                }));
            }

            futures.add(pool.submit(() -> {
                startGate.await();
                for (int i = 0; i < 40 && !stopping.get(); i++) {
                    try {
                        core.setTriggerEnabled(evt.id(), i % 2 == 0);
                    } catch (IllegalStateException closed) {
                        break;
                    }
                }
                return null;
            }));

            futures.add(pool.submit(() -> {
                startGate.await();
                for (int i = 0; i < 30 && !stopping.get(); i++) {
                    try {
                        core.updateTrigger(
                            evt.id(),
                            "merge-probe",
                            CoreTriggersTest.MergeOp.class.getName(),
                            new CoreTriggersTest.MergeOp.Input("cfg-" + i, 42, true, "keep"),
                            new EventTrigger.Config("merge.probe"),
                            true
                        );
                    } catch (IllegalStateException closed) {
                        break;
                    }
                }
                return null;
            }));

            startGate.countDown();
            Thread.sleep(15 + round * 5L);
            client.disconnect();
            core.stop();
            stopping.set(true);

            pool.shutdown();
            assertTrue(pool.awaitTermination(15, TimeUnit.SECONDS), "Concurrent workers timed out / deadlocked");
            for (Future<?> f : futures) {
                f.get(5, TimeUnit.SECONDS);
            }

            // Every Run admitted by emitEvent before Core.stop() must have completed and persisted before stop() returned.
            var db = new Database(tempDir.resolve("escoria.db"));
            db.open();
            try {
                for (UUID runId : admittedRunIds) {
                    var persisted = db.getRun(runId);
                    assertNotNull(persisted, "Round " + round + ": Admitted Run " + runId + " missing from SQLite after Core.stop()");
                    assertNotNull(persisted.finishedAt(), "Round " + round + ": Admitted Run " + runId + " did not finish before Core.stop()");
                }
            } finally {
                db.close();
            }
        }
    }

    @Test
    void independentEventBindingsToSameOperationIsolateFailuresAndSurviveRestart() throws Exception {
        var failingSibling = client.createTrigger(
            EventTrigger.class.getName(),
            "failing-sibling",
            IntInputOp.class.getName(),
            null,
            new EventTrigger.Config("shared.event"),
            true
        );
        var bindingA = client.createTrigger(
            EventTrigger.class.getName(),
            "same-op-a",
            CoreTriggersTest.MergeOp.class.getName(),
            new CoreTriggersTest.MergeOp.Input("cfg-a", 1, false, "init-a"),
            new EventTrigger.Config("shared.event"),
            true
        );
        var bindingB = client.createTrigger(
            EventTrigger.class.getName(),
            "same-op-b",
            CoreTriggersTest.MergeOp.class.getName(),
            new CoreTriggersTest.MergeOp.Input("cfg-b", 2, true, "init-b"),
            new EventTrigger.Config("shared.event"),
            true
        );

        // Object payload fails IntInputOp input decoding on failingSibling,
        // yet both independent bindings to MergeOp must still fire cleanly.
        List<UUID> runIds = client.emitEvent("shared.event", Map.of("note", "from-event"));
        assertEquals(2, runIds.size());
        var out0 = JSON.treeToValue(awaitRun(runIds.get(0)).output(), CoreTriggersTest.MergeOp.Result.class);
        var out1 = JSON.treeToValue(awaitRun(runIds.get(1)).output(), CoreTriggersTest.MergeOp.Result.class);
        assertEquals(new CoreTriggersTest.MergeOp.Result("cfg-a", 1, false, "from-event"), out0);
        assertEquals(new CoreTriggersTest.MergeOp.Result("cfg-b", 2, true, "from-event"), out1);

        // Disable one binding and restart Core; only the other enabled binding fires.
        client.setTriggerEnabled(bindingA.id(), false);
        client.deleteTrigger(failingSibling.id());
        client.disconnect();
        core.stop();

        core = new Core(tempDir);
        core.start();
        client = new CoreClient();
        client.connect(core.getSocketPath());

        List<UUID> afterRestart = client.emitEvent("shared.event", Map.of("note", "post-restart"));
        assertEquals(1, afterRestart.size());
        var postRun = awaitRun(afterRestart.get(0));
        assertEquals("same-op-b", postRun.callerId());
        assertEquals(
            new CoreTriggersTest.MergeOp.Result("cfg-b", 2, true, "post-restart"),
            JSON.treeToValue(postRun.output(), CoreTriggersTest.MergeOp.Result.class)
        );
        assertNotNull(bindingB);
    }

    @Test
    void unreadableDocumentRecordsFailureWithoutStoppingDirectoryWatcher() throws Exception {
        client.createTrigger(
            DirectoryTrigger.class.getName(),
            "doc-resilience",
            DocumentTextExtract.class.getName(),
            null,
            new DirectoryTrigger.Config("doc-inbox", List.of("docx")),
            true
        );

        Path inbox = tempDir.resolve("doc-inbox");
        Path staging = tempDir.resolve("doc-staging");
        Files.createDirectories(staging);

        // Drop a corrupt/unreadable .docx; the Run should record an exception without breaking the watcher.
        Files.writeString(inbox.resolve("corrupt.docx"), "not-a-valid-zip-docx");
        var failedRun = awaitRunByCallerCount("doc-resilience", 1);
        assertNotNull(failedRun.exception(), "Corrupt .docx should produce a recorded Run failure");

        // Subsequent valid .docx moved into the same folder still succeeds cleanly.
        Path stagedValid = staging.resolve("valid.docx");
        try (var doc = new XWPFDocument();
             OutputStream out = Files.newOutputStream(stagedValid)) {
            doc.createParagraph().createRun().setText("Recovered after unreadable arrival");
            doc.write(out);
        }
        Files.move(stagedValid, inbox.resolve("valid.docx"));

        var secondRun = awaitRunByCallerCount("doc-resilience", 2);
        var allRuns = client.getSessionRunSummaries().stream()
            .filter(s -> "doc-resilience".equals(s.callerId()) && s.finishedAt() != null)
            .toList();
        assertEquals(2, allRuns.size());
        var succeeded = allRuns.stream()
            .filter(s -> !s.failed())
            .findFirst()
            .orElseThrow(() -> new AssertionError("Expected a successful Run after corrupt arrival"));
        var succeededDto = client.getRun(succeeded.id());
        assertNull(succeededDto.exception());
        DocumentTextExtract.Result extracted = JSON.treeToValue(succeededDto.output(), DocumentTextExtract.Result.class);
        assertTrue(extracted.pages().get(0).text().contains("Recovered after unreadable arrival"));
        assertNotNull(secondRun);
    }

    @Test
    void documentArrivingInPartsCompletesInOneRun() throws Exception {
        client.createTrigger(DirectoryTrigger.class.getName(), "slow-copy", DocumentTextExtract.class.getName(),
            null, new DirectoryTrigger.Config("inbox", List.of("docx")), true);
        byte[] bytes;
        try (var doc = new XWPFDocument(); var buffer = new java.io.ByteArrayOutputStream()) {
            doc.createParagraph().createRun().setText("finished document");
            doc.write(buffer);
            bytes = buffer.toByteArray();
        }
        try (var stream = Files.newOutputStream(tempDir.resolve("inbox/slow.docx"))) {
            stream.write(bytes, 0, 20);
            stream.flush();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (client.getSessionRunSummaries().isEmpty() && System.nanoTime() < deadline) {
                Thread.sleep(25);
            }
            assertFalse(client.getSessionRunSummaries().isEmpty());
            Thread.sleep(300);
            stream.write(bytes, 20, bytes.length - 20);
        }
        var run = awaitRunByCaller("slow-copy");
        assertNull(run.exception());
        var result = JSON.treeToValue(run.output(), DocumentTextExtract.Result.class);
        assertEquals("finished document", result.pages().getFirst().text().strip());
        assertEquals(1, countFinishedRunsByCaller("slow-copy"));
    }

    private static boolean isWatcherThreadAlive() {
        return Thread.getAllStackTraces().keySet().stream()
            .anyMatch(t -> "directory-trigger-watcher".equals(t.getName()) && t.isAlive());
    }

    private escoria.protocol.RunDTO awaitRun(UUID runId) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            var dto = client.getRun(runId);
            if (dto != null && dto.finishedAt() != null) {
                return dto;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Timed out waiting for Run " + runId);
    }

    private escoria.protocol.RunDTO awaitRunByCaller(String callerId) throws IOException, InterruptedException {
        return awaitRunByCallerCount(callerId, 1);
    }

    private escoria.protocol.RunDTO awaitRunByCallerCount(String callerId, int expectedCount)
        throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            var finished = client.getSessionRunSummaries().stream()
                .filter(s -> callerId.equals(s.callerId()) && s.finishedAt() != null)
                .toList();
            if (finished.size() >= expectedCount) {
                return client.getRun(finished.get(0).id());
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for " + expectedCount + " runs from caller " + callerId);
    }

    private long countFinishedRunsByCaller(String callerId) throws IOException {
        return client.getSessionRunSummaries().stream()
            .filter(s -> callerId.equals(s.callerId()) && s.finishedAt() != null)
            .count();
    }
}
