package escoria.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import escoria.operations.comparison.LineDiff;
import escoria.protocol.CoreClient;
import escoria.protocol.DeclaredEvent;
import escoria.protocol.Notification;
import escoria.protocol.RunSummary;
import escoria.protocol.TriggerDTO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreTriggersAndLifecycleTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    @TempDir
    Path tempDir;

    @Test
    void eventDirectoryScheduleTriggersPersistenceAndLifecycleWorkEndToEnd() throws Exception {
        String previousRoot = System.getProperty("escoria.root");
        if (previousRoot == null) {
            System.setProperty("escoria.root", tempDir.resolve("root").toString());
        }

        var createdTriggerIds = new ArrayList<UUID>();
        Core core = new Core();
        CoreClient client = new CoreClient();
        try {
            core.start();
            client.connect();

            // 1. Built-in lifecycle events are declared at startup.
            List<DeclaredEvent> initialEvents = client.getEvents();
            assertTrue(initialEvents.stream().anyMatch(e -> TriggerRegistry.EVENT_CORE_STARTUP.equals(e.name())));
            assertTrue(initialEvents.stream().anyMatch(e -> TriggerRegistry.EVENT_RUN_FINISHED.equals(e.name())));

            // 2. EventTrigger with no static input binds emitted payload directly to a record input.
            String payloadEvent = "test.companion.diff." + UUID.randomUUID();
            client.declareEvent(payloadEvent, "Test event with structured payload");
            assertTrue(client.getEvents().stream().anyMatch(e -> payloadEvent.equals(e.name())));

            TriggerDTO savedEventTrigger = client.saveTrigger(new TriggerDTO(
                null,
                "Test Event Diff",
                EventTrigger.class.getName(),
                MAPPER.valueToTree(new EventTrigger.Config(payloadEvent)),
                LineDiff.class.getName(),
                null,
                true
            ));
            createdTriggerIds.add(savedEventTrigger.id());
            assertNotNull(savedEventTrigger.id());
            assertTrue(client.getTriggers().stream().anyMatch(t -> savedEventTrigger.id().equals(t.id())));

            String expectedCaller = "trigger:" + savedEventTrigger.id();
            client.emit(payloadEvent, Map.of("original", "alpha\nbeta", "revised", "alpha\ngamma"));
            List<RunSummary> afterFirstEmit = waitForRuns(client, expectedCaller, 1);
            assertEquals(1, afterFirstEmit.size());
            assertFalse(afterFirstEmit.getFirst().failed());
            var diffRun = client.getRun(afterFirstEmit.getFirst().id());
            assertEquals(1, diffRun.output().get("unchanged").asInt());
            assertEquals(1, diffRun.output().get("inserted").asInt());
            assertEquals(1, diffRun.output().get("deleted").asInt());

            // Disable live -> emit does NOT fire
            client.setTriggerEnabled(savedEventTrigger.id(), false);
            client.emit(payloadEvent, Map.of("original", "a", "revised", "b"));
            Thread.sleep(150);
            assertEquals(1, countRuns(client, expectedCaller));

            // Re-enable live -> emit fires again without restart
            client.setTriggerEnabled(savedEventTrigger.id(), true);
            client.emit(payloadEvent, Map.of("original", "a", "revised", "b"));
            assertEquals(2, waitForRuns(client, expectedCaller, 2).size());

            // 3. core.run.finished trigger observes another trigger's Run without self-retriggering infinitely.
            var diffInput = new LineDiff.Input("one", "two");
            TriggerDTO onFinishTrigger = client.saveTrigger(new TriggerDTO(
                null,
                "Follow-up on finish",
                EventTrigger.class.getName(),
                MAPPER.valueToTree(new EventTrigger.Config(TriggerRegistry.EVENT_RUN_FINISHED)),
                LineDiff.class.getName(),
                MAPPER.valueToTree(diffInput),
                true
            ));
            createdTriggerIds.add(onFinishTrigger.id());
            String finishCaller = "trigger:" + onFinishTrigger.id();

            client.emit(payloadEvent, Map.of("original", "x", "revised", "y"));
            assertEquals(1, waitForRuns(client, finishCaller, 1).size());
            Thread.sleep(150);
            // Must NOT self-retrigger from its own finished Run.
            assertEquals(1, countRuns(client, finishCaller));
            client.deleteTrigger(onFinishTrigger.id());
            createdTriggerIds.remove(onFinishTrigger.id());

            // 4. DirectoryTrigger fires when a matching file arrives in a watched directory.
            Path watchDir = tempDir.resolve("inbox");
            Files.createDirectories(watchDir);
            TriggerDTO savedDirTrigger = client.saveTrigger(new TriggerDTO(
                null,
                "Test Directory Watch",
                DirectoryTrigger.class.getName(),
                MAPPER.valueToTree(new DirectoryTrigger.Config(watchDir.toString(), List.of(".txt"))),
                LineDiff.class.getName(),
                MAPPER.valueToTree(diffInput),
                true
            ));
            createdTriggerIds.add(savedDirTrigger.id());

            Files.writeString(watchDir.resolve("ignored.log"), "skip");
            Files.writeString(watchDir.resolve("note.txt"), "hello");
            String dirCaller = "trigger:" + savedDirTrigger.id();
            assertEquals(1, waitForRuns(client, dirCaller, 1).size());

            // 5. ScheduleTrigger fires immediately when runImmediately = true and stops on delete.
            TriggerDTO savedSched = client.saveTrigger(new TriggerDTO(
                null,
                "Test Schedule",
                ScheduleTrigger.class.getName(),
                MAPPER.valueToTree(new ScheduleTrigger.Config(30, true)),
                LineDiff.class.getName(),
                MAPPER.valueToTree(diffInput),
                true
            ));
            createdTriggerIds.add(savedSched.id());
            String schedCaller = "trigger:" + savedSched.id();
            assertEquals(1, waitForRuns(client, schedCaller, 1).size());
            client.deleteTrigger(savedSched.id());
            createdTriggerIds.remove(savedSched.id());

            // 6. Restart restores persisted triggers from SQLite and reactivates them live.
            client.disconnect();
            core.stop();
            core = new Core();
            core.start();
            client.connect();
            assertTrue(client.getTriggers().stream().anyMatch(t -> savedEventTrigger.id().equals(t.id())));
            client.emit(payloadEvent, Map.of("original", "restarted", "revised", "ok"));
            assertEquals(1, waitForRuns(client, expectedCaller, 1).size());

            // 7. #176 Notification publisher control: post -> update -> withdraw.
            UUID noticeId = core.notifyOwner("Step 1 of 2");
            assertNotNull(noticeId);
            List<Notification> notices = client.getNotifications();
            assertTrue(notices.stream().anyMatch(n -> noticeId.equals(n.id()) && "Step 1 of 2".equals(n.message())));

            assertTrue(core.updateNotification(noticeId, "Step 2 of 2"));
            notices = client.getNotifications();
            assertTrue(notices.stream().anyMatch(n -> noticeId.equals(n.id()) && "Step 2 of 2".equals(n.message())));

            assertTrue(core.withdrawNotification(noticeId));
            assertFalse(core.withdrawNotification(noticeId));
            assertTrue(client.getNotifications().stream().noneMatch(n -> noticeId.equals(n.id())));

            // 8. #175 Ongoing-Run termination via stopRun(UUID) and during Core.stop().
            var started1 = new CountDownLatch(1);
            var ticks1 = new AtomicInteger();
            Run loop1 = core.run(new LoopingOperation(core, started1, ticks1), null);
            assertTrue(started1.await(5, TimeUnit.SECONDS));
            assertTrue(client.stopRun(loop1.getId()));
            assertEquals("stopped", loop1.<String>await());
            assertTrue(loop1.isStopRequested());
            assertFalse(client.stopRun(loop1.getId()));

            var started2 = new CountDownLatch(1);
            var ticks2 = new AtomicInteger();
            Run loop2 = core.run(new LoopingOperation(core, started2, ticks2), null);
            assertTrue(started2.await(5, TimeUnit.SECONDS));

            for (UUID id : createdTriggerIds) {
                client.deleteTrigger(id);
            }
            createdTriggerIds.clear();
            client.disconnect();

            long beforeStop = System.currentTimeMillis();
            core.stop();
            long elapsed = System.currentTimeMillis() - beforeStop;
            assertTrue(elapsed < 5000, "Core.stop() should interrupt ongoing Runs promptly, took " + elapsed + " ms");
            assertNotNull(loop2.getFinishedAt());
            assertTrue(loop2.isStopRequested());
        } finally {
            try {
                for (UUID id : createdTriggerIds) {
                    try {
                        core.deleteTrigger(id);
                    } catch (RuntimeException ignored) {
                        // Core may already be stopped.
                    }
                }
                client.disconnect();
            } catch (Exception ignored) {
                // Best-effort cleanup.
            }
            core.stop();
            if (previousRoot == null) {
                System.clearProperty("escoria.root");
            }
        }
    }

    @Test
    void hotkeyShortcutParserHandlesModifiersAndRejectsInvalidInput() {
        var parsed = HotkeyTrigger.parseShortcut("Ctrl+Alt+E");
        assertEquals('E', parsed.virtualKey());
        assertTrue((parsed.modifiers() & 0x0002) != 0);
        assertTrue((parsed.modifiers() & 0x0001) != 0);

        var fn = HotkeyTrigger.parseShortcut("Alt+Shift+F5");
        assertEquals(0x74, fn.virtualKey());

        var space = HotkeyTrigger.parseShortcut("Ctrl+Space");
        assertEquals(0x20, space.virtualKey());

        assertThrows(IllegalArgumentException.class, () -> HotkeyTrigger.parseShortcut("Ctrl+Alt"));
        assertThrows(IllegalArgumentException.class, () -> HotkeyTrigger.parseShortcut("Ctrl+A+B"));
        assertThrows(IllegalArgumentException.class, () -> HotkeyTrigger.parseShortcut("Ctrl+UNKNOWNKEY"));
    }

    private static List<RunSummary> waitForRuns(CoreClient client, String callerId, int minCount) throws Exception {
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline) {
            var matching = client.getSessionRunSummaries().stream()
                .filter(r -> callerId.equals(r.callerId()) && r.finishedAt() != null)
                .toList();
            if (matching.size() >= minCount) {
                return matching;
            }
            Thread.sleep(30);
        }
        return client.getSessionRunSummaries().stream()
            .filter(r -> callerId.equals(r.callerId()) && r.finishedAt() != null)
            .toList();
    }

    private static int countRuns(CoreClient client, String callerId) throws Exception {
        return (int) client.getSessionRunSummaries().stream()
            .filter(r -> callerId.equals(r.callerId()))
            .count();
    }

    private static final class LoopingOperation extends Operation<Void, String> {
        private final CountDownLatch started;
        private final AtomicInteger ticks;

        LoopingOperation(Core core, CountDownLatch started, AtomicInteger ticks) {
            super(core);
            this.started = started;
            this.ticks = ticks;
        }

        @Override
        protected String execute(Void input, Consumer<String> output) {
            started.countDown();
            while (!Thread.currentThread().isInterrupted()) {
                ticks.incrementAndGet();
                try {
                    Thread.sleep(20);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            return "stopped";
        }
    }
}
