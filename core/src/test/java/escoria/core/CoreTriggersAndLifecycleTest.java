package escoria.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import escoria.families.OptionResolve;
import escoria.operations.comparison.LineDiff;
import escoria.operations.document.DocumentTextExtract;
import escoria.operations.extraction.PatternExtract;
import escoria.protocol.CoreClient;
import escoria.protocol.DeclaredEvent;
import escoria.protocol.Notification;
import escoria.protocol.RunSummary;
import escoria.protocol.TriggerDTO;
import escoria.protocol.TriggerTypeDTO;
import escoria.routines.reference.CascadeOptionResolveRoutine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreTriggersAndLifecycleTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    @TempDir
    Path tempDir;

    @Test
    void triggerTypesEventsTypedPayloadsAndRestartPersistenceWork() throws Exception {
        var createdIds = new ArrayList<UUID>();
        Core core = startCore();
        CoreClient client = new CoreClient();
        try {
            client.connect();

            // 1. Concrete Trigger<C> subclasses are discovered with their Config schemas.
            List<TriggerTypeDTO> types = client.getTriggerTypes();
            assertTrue(types.stream().anyMatch(t -> EventTrigger.class.getName().equals(t.className())
                && t.configType() != null && t.configType().fields() != null));
            assertTrue(types.stream().anyMatch(t -> DirectoryTrigger.class.getName().equals(t.className())));
            assertTrue(types.stream().anyMatch(t -> ScheduleTrigger.class.getName().equals(t.className())));
            assertTrue(types.stream().anyMatch(t -> HotkeyTrigger.class.getName().equals(t.className())));

            // 2. Built-in lifecycle events are declared in one startup transaction.
            List<DeclaredEvent> events = client.getEvents();
            assertTrue(events.stream().anyMatch(e -> TriggerRegistry.EVENT_CORE_STARTUP.equals(e.name())));
            assertTrue(events.stream().anyMatch(e -> TriggerRegistry.EVENT_CORE_SHUTDOWN.equals(e.name())));
            assertTrue(events.stream().anyMatch(e -> TriggerRegistry.EVENT_RUN_FINISHED.equals(e.name())));

            // 3. Nested typed record JSON payload decodes cleanly at CoreEndpoints boundary.
            String eventName = "test.typed." + UUID.randomUUID();
            client.declareEvent(eventName, "Nested typed event");
            TriggerDTO trigger = client.saveTrigger(new TriggerDTO(
                null,
                "Nested Extract Trigger",
                EventTrigger.class.getName(),
                MAPPER.valueToTree(new EventTrigger.Config(eventName)),
                PatternExtract.class.getName(),
                null,
                true
            ));
            createdIds.add(trigger.id());
            String caller = "trigger:" + trigger.id();

            client.emit(eventName, Map.of(
                "sourceText", "Total: 42 EUR",
                "target", Map.of("fieldName", "Total", "description", "", "patternHint", "")
            ));
            var runs = waitForRuns(client, caller, 1);
            assertEquals(1, runs.size());
            assertFalse(runs.getFirst().failed());
            var detail = client.getRun(runs.getFirst().id());
            assertTrue(detail.output().get("found").asBoolean());
            assertEquals("42 EUR", detail.output().get("value").asString());

            // 4. Incompatible payload is rejected cleanly without running the Operation with null.
            client.emit(eventName, "not-a-valid-extract-input");
            Thread.sleep(150);
            assertEquals(1, countRuns(client, caller));

            // 5. Disable live -> restart keeps it disabled -> re-enable live fires again.
            client.setTriggerEnabled(trigger.id(), false);
            client.disconnect();
            core.stop();

            core = startCore();
            client.connect();
            TriggerDTO restored = client.getTriggers().stream()
                .filter(t -> trigger.id().equals(t.id())).findFirst().orElseThrow();
            assertFalse(restored.enabled());

            client.emit(eventName, Map.of(
                "sourceText", "Total: 99 EUR",
                "target", Map.of("fieldName", "Total", "description", "", "patternHint", "")
            ));
            Thread.sleep(150);
            assertEquals(0, countRuns(client, caller));

            client.setTriggerEnabled(trigger.id(), true);
            client.emit(eventName, Map.of(
                "sourceText", "Total: 99 EUR",
                "target", Map.of("fieldName", "Total", "description", "", "patternHint", "")
            ));
            assertEquals(1, waitForRuns(client, caller, 1).size());
        } finally {
            cleanup(core, client, createdIds);
        }
    }

    @Test
    void runFinishedTriggerNeverForkBombsWithRoutinesOrMultipleObservers() throws Exception {
        var createdIds = new ArrayList<UUID>();
        Core core = startCore();
        CoreClient client = new CoreClient();
        try {
            client.connect();

            // Register TWO separate core.run.finished triggers (including a Routine that invokes child Operations).
            var diffInput = new LineDiff.Input("a", "b");
            TriggerDTO obsA = client.saveTrigger(new TriggerDTO(
                null,
                "Observer A",
                EventTrigger.class.getName(),
                MAPPER.valueToTree(new EventTrigger.Config(TriggerRegistry.EVENT_RUN_FINISHED)),
                LineDiff.class.getName(),
                MAPPER.valueToTree(diffInput),
                true
            ));
            createdIds.add(obsA.id());

            // Observer B is a Routine (CascadeOptionResolveRoutine) that spawns child Operations via core.run(...).
            var resolveInput = new OptionResolve.Input(
                "alpha",
                List.of(new OptionResolve.Option("a", "alpha", List.of()), new OptionResolve.Option("b", "beta", List.of()))
            );
            TriggerDTO obsB = client.saveTrigger(new TriggerDTO(
                null,
                "Observer B Routine",
                EventTrigger.class.getName(),
                MAPPER.valueToTree(new EventTrigger.Config(TriggerRegistry.EVENT_RUN_FINISHED)),
                CascadeOptionResolveRoutine.class.getName(),
                MAPPER.valueToTree(resolveInput),
                true
            ));
            createdIds.add(obsB.id());

            // Fire one normal Run; both observers must run exactly once and NEVER ping-pong or fork-bomb.
            UUID normalRun = client.run(LineDiff.class.getName(), diffInput, "test");
            waitForRunFinish(client, normalRun);

            String callerA = "trigger:" + obsA.id();
            String callerB = "trigger:" + obsB.id();
            assertEquals(1, waitForRuns(client, callerA, 1).size());
            assertEquals(1, waitForRuns(client, callerB, 1).size());
            Thread.sleep(250);
            assertEquals(1, countRuns(client, callerA));
            assertEquals(1, countRuns(client, callerB));
        } finally {
            cleanup(core, client, createdIds);
        }
    }

    @Test
    void directoryTriggerDynamicPathBindingScheduleRollbackAndThreadCleanupWork() throws Exception {
        var createdIds = new ArrayList<UUID>();
        Core core = startCore();
        CoreClient client = new CoreClient();
        try {
            client.connect();

            // 1. DirectoryTrigger with input = null binds file path directly to single-String record DocumentTextExtract.Input.
            Path watchDir = tempDir.resolve("dynamic-inbox");
            Files.createDirectories(watchDir);
            TriggerDTO dirTrigger = client.saveTrigger(new TriggerDTO(
                null,
                "Dynamic File Trigger",
                DirectoryTrigger.class.getName(),
                MAPPER.valueToTree(new DirectoryTrigger.Config(watchDir.toString(), List.of(".txt"))),
                DocumentTextExtract.class.getName(),
                null,
                true
            ));
            createdIds.add(dirTrigger.id());

            Files.writeString(watchDir.resolve("skip.log"), "ignored");
            Path createdFile = watchDir.resolve("sample.txt");
            Files.writeString(createdFile, "hello");
            String dirCaller = "trigger:" + dirTrigger.id();
            var dirRuns = waitForRuns(client, dirCaller, 1);
            assertEquals(1, dirRuns.size());
            var dirRun = client.getRun(dirRuns.getFirst().id());
            assertEquals(createdFile.toString(), dirRun.input().get("filePath").asString());

            // 2. ScheduleTrigger fires and stops cleanly on delete.
            TriggerDTO sched = client.saveTrigger(new TriggerDTO(
                null,
                "Periodic Diff",
                ScheduleTrigger.class.getName(),
                MAPPER.valueToTree(new ScheduleTrigger.Config(60, true)),
                LineDiff.class.getName(),
                MAPPER.valueToTree(new LineDiff.Input("x", "y")),
                true
            ));
            createdIds.add(sched.id());
            assertEquals(1, waitForRuns(client, "trigger:" + sched.id(), 1).size());
            client.deleteTrigger(sched.id());
            createdIds.remove(sched.id());

            // 3. Activation failure rolls back cleanly: neither SQLite nor memory gets a desynced trigger.
            Path blockingFile = tempDir.resolve("not-a-directory");
            Files.writeString(blockingFile, "file blocks createDirectories");
            int beforeCount = client.getTriggers().size();
            assertThrows(IllegalStateException.class, () -> client.saveTrigger(new TriggerDTO(
                null,
                "Broken Dir Trigger",
                DirectoryTrigger.class.getName(),
                MAPPER.valueToTree(new DirectoryTrigger.Config(blockingFile.toString(), List.of())),
                LineDiff.class.getName(),
                MAPPER.valueToTree(new LineDiff.Input("a", "b")),
                true
            )));
            assertEquals(beforeCount, client.getTriggers().size());

            // 4. Windows real hotkey registration + clean unregistration + thread teardown.
            if (WindowsHotkeys.isSupported()) {
                TriggerDTO hotkey = client.saveTrigger(new TriggerDTO(
                    null,
                    "Test Hotkey",
                    HotkeyTrigger.class.getName(),
                    MAPPER.valueToTree(new HotkeyTrigger.Config("Ctrl+Alt+Shift+F12")),
                    LineDiff.class.getName(),
                    MAPPER.valueToTree(new LineDiff.Input("a", "b")),
                    true
                ));
                createdIds.add(hotkey.id());
                client.deleteTrigger(hotkey.id());
                createdIds.remove(hotkey.id());
            }

            for (UUID id : new ArrayList<>(createdIds)) {
                client.deleteTrigger(id);
            }
            createdIds.clear();
            client.disconnect();
            core.stop();

            // Verify zero leaked trigger threads remain alive after Core.stop().
            Thread.sleep(150);
            for (Thread t : Thread.getAllStackTraces().keySet()) {
                String name = t.getName();
                assertFalse(
                    name.equals("trigger-directory-watch")
                        || name.equals("trigger-scheduler")
                        || name.equals("trigger-hotkey-loop"),
                    "Leaked trigger thread after Core.stop(): " + name
                );
            }
        } finally {
            cleanup(core, client, createdIds);
        }
    }

    @Test
    void notificationsUpdateWithdrawCancelAskAndStopRunWork() throws Exception {
        Core core = startCore();
        CoreClient client = new CoreClient();
        try {
            client.connect();

            // 1. Notification post -> update -> withdraw.
            UUID noticeId = core.notifyOwner("Step 1 of 2");
            assertNotNull(noticeId);
            assertTrue(core.updateNotification(noticeId, "Step 2 of 2"));
            assertTrue(client.getNotifications().stream()
                .anyMatch(n -> noticeId.equals(n.id()) && "Step 2 of 2".equals(n.message())));
            assertTrue(core.withdrawNotification(noticeId));
            assertFalse(core.withdrawNotification(noticeId));

            // 2. Withdrawing a pending askOwner cancels the blocked waiter cleanly.
            var askFuture = CompletableFuture.supplyAsync(() -> core.askOwner("Need answer"));
            UUID questionId = waitForNotificationId(client, "Need answer");
            assertTrue(core.withdrawNotification(questionId));
            assertThrows(Exception.class, () -> askFuture.get(3, TimeUnit.SECONDS));

            // 3. stopRun(UUID) stops an active looping Run, and Core.stop() interrupts another promptly.
            var started1 = new CountDownLatch(1);
            Run loop1 = core.run(new LoopingOperation(core, started1), null);
            assertTrue(started1.await(5, TimeUnit.SECONDS));
            assertTrue(client.stopRun(loop1.getId()));
            assertEquals("stopped", loop1.<String>await());
            assertFalse(client.stopRun(loop1.getId()));

            var started2 = new CountDownLatch(1);
            Run loop2 = core.run(new LoopingOperation(core, started2), null);
            assertTrue(started2.await(5, TimeUnit.SECONDS));

            client.disconnect();
            long beforeStop = System.currentTimeMillis();
            core.stop();
            long elapsed = System.currentTimeMillis() - beforeStop;
            assertTrue(elapsed < 5000, "Core.stop() should interrupt ongoing Runs promptly, took " + elapsed + " ms");
            assertNotNull(loop2.getFinishedAt());
            assertNull(core.notifyOwner("after stop"));
        } finally {
            try { client.disconnect(); } catch (Exception ignored) {}
            core.stop();
        }
    }

    @Test
    void startupAndShutdownEventsFireAndShutdownRoutineCanInvokeChildRuns() throws Exception {
        Core core = startCore();
        CoreClient client = new CoreClient();
        try {
            client.connect();
            var diffInput = new LineDiff.Input("before", "after");
            var resolveInput = new OptionResolve.Input(
                "alpha",
                List.of(new OptionResolve.Option("a", "alpha", List.of()), new OptionResolve.Option("b", "beta", List.of()))
            );

            TriggerDTO onStartup = client.saveTrigger(new TriggerDTO(
                null,
                "On Startup Diff",
                EventTrigger.class.getName(),
                MAPPER.valueToTree(new EventTrigger.Config(TriggerRegistry.EVENT_CORE_STARTUP)),
                LineDiff.class.getName(),
                MAPPER.valueToTree(diffInput),
                true
            ));
            TriggerDTO onShutdown = client.saveTrigger(new TriggerDTO(
                null,
                "On Shutdown Routine",
                EventTrigger.class.getName(),
                MAPPER.valueToTree(new EventTrigger.Config(TriggerRegistry.EVENT_CORE_SHUTDOWN)),
                CascadeOptionResolveRoutine.class.getName(),
                MAPPER.valueToTree(resolveInput),
                true
            ));

            // Stop Core -> core.shutdown must fire CascadeOptionResolveRoutine (which calls core.run) cleanly.
            client.disconnect();
            core.stop();

            // Restart Core -> core.startup fires AND SQLite holds the completed, unfailed core.shutdown Run.
            core = startCore();
            client.connect();
            String startupCaller = "trigger:" + onStartup.id();
            String shutdownCaller = "trigger:" + onShutdown.id();

            var startupRuns = waitForRuns(client, startupCaller, 1);
            assertEquals(1, startupRuns.size());
            assertFalse(startupRuns.getFirst().failed());

            var allRuns = client.getRunSummaries();
            var shutdownRuns = allRuns.stream().filter(r -> shutdownCaller.equals(r.callerId())).toList();
            assertEquals(1, shutdownRuns.size(), "Expected core.shutdown trigger to record 1 completed Run");
            assertNotNull(shutdownRuns.getFirst().finishedAt());
            assertFalse(shutdownRuns.getFirst().failed(), "core.shutdown Routine must not be interrupted or hit null executor");
        } finally {
            try { client.disconnect(); } catch (Exception ignored) {}
            core.stop();
        }
    }

    @Test
    void hotkeyShortcutParserEnforcesModifiersAndRejectsInvalidInput() {
        var parsed = HotkeyTrigger.parseShortcut("Ctrl+Alt+E");
        assertEquals('E', parsed.virtualKey());
        assertTrue((parsed.modifiers() & 0x0002) != 0);
        assertTrue((parsed.modifiers() & 0x0001) != 0);

        // Standalone F-keys are permitted; standalone normal typing keys are rejected.
        assertEquals(0x7B, HotkeyTrigger.parseShortcut("F12").virtualKey());
        assertThrows(IllegalArgumentException.class, () -> HotkeyTrigger.parseShortcut("A"));
        assertThrows(IllegalArgumentException.class, () -> HotkeyTrigger.parseShortcut("Space"));
        assertThrows(IllegalArgumentException.class, () -> HotkeyTrigger.parseShortcut("Ctrl+Alt"));
        assertThrows(IllegalArgumentException.class, () -> HotkeyTrigger.parseShortcut("Ctrl+A+B"));
        assertThrows(IllegalArgumentException.class, () -> HotkeyTrigger.parseShortcut("Ctrl+UNKNOWNKEY"));
    }

    private Core startCore() throws Exception {
        Core core = new Core(tempDir.resolve("root"));
        core.start();
        return core;
    }

    private static void cleanup(Core core, CoreClient client, List<UUID> triggerIds) {
        try {
            for (UUID id : triggerIds) {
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
    }

    private static UUID waitForNotificationId(CoreClient client, String message) throws Exception {
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline) {
            for (Notification n : client.getNotifications()) {
                if (message.equals(n.message())) {
                    return n.id();
                }
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Timed out waiting for notification: " + message);
    }

    private static void waitForRunFinish(CoreClient client, UUID id) throws Exception {
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline) {
            var run = client.getRun(id);
            if (run != null && run.finishedAt() != null) {
                return;
            }
            Thread.sleep(25);
        }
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

        LoopingOperation(Core core, CountDownLatch started) {
            super(core);
            this.started = started;
        }

        @Override
        protected String execute(Void input, Consumer<String> output) {
            started.countDown();
            while (!Thread.currentThread().isInterrupted()) {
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
