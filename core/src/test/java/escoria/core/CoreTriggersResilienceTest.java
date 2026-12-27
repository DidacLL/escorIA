package escoria.core;

import escoria.protocol.CoreClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreTriggersResilienceTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    @TempDir
    Path tempDir;

    private Core core;
    private CoreClient client;

    @BeforeEach
    void setUp() throws IOException {
        core = new Core(tempDir, 0);
        core.start();
        client = new CoreClient();
        client.connect(core.getPort());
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
        core = new Core(tempDir, 0);
        core.start();
        client = new CoreClient();
        client.connect(core.getPort());

        var loaded = client.getTriggers();
        assertEquals(3, loaded.size());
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

        // Disabling the second stops the watcher thread cleanly.
        client.setTriggerEnabled(t2.id(), false);
        assertFalse(core.getDirectoryWatcher().isWatching());
        assertFalse(isWatcherThreadAlive());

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
        // disable/delete ephemeral and verify watcher thread exits cleanly.
        client.deleteTrigger(survivor.id());
        client.deleteTrigger(ephemeral.id());
        assertFalse(core.getDirectoryWatcher().isWatching());
        assertFalse(isWatcherThreadAlive());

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
        while (System.nanoTime() < deadline && isWatcherThreadAlive()) {
            Thread.sleep(50);
        }
        assertFalse(isWatcherThreadAlive(),
            "Watcher thread should exit cleanly after the only watched directory is deleted on disk");
        assertFalse(core.getDirectoryWatcher().isWatching());

        // Disabling/deleting the trigger afterwards must succeed cleanly.
        client.setTriggerEnabled(solo.id(), false);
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
                core = new Core(tempDir, 0);
                core.start();
                client = new CoreClient();
                client.connect(core.getPort());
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
