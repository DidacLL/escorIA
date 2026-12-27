package escoria.companion;

import escoria.companion.CompanionCoreGateway.PollSnapshot;
import escoria.companion.CompanionSearchIndex.Entry;
import escoria.companion.CompanionSearchIndex.EntryKind;
import escoria.protocol.CoreClient;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.RunSummary;
import escoria.protocol.TriggerDTO;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompanionCoreGatewayAndSearchTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void gatewayDeclaresEventsOncePerConnectionAndRedeclaratesAfterTransientIoFailure() throws Exception {
        var client = new StubCoreClient();
        var gateway = new CompanionCoreGateway(() -> client);

        try {
            PollSnapshot first = gateway.fetchSnapshot();
            assertEquals(CompanionEvents.all().size(), client.declaredEvents.size());
            assertEquals(7, client.declaredEvents.size());
            assertEquals(1, first.notifications().size());

            // Second poll reuses cached event declaration state without re-declaring
            gateway.fetchSnapshot();
            assertEquals(7, client.declaredEvents.size());

            // Transient IOException resets declaration state
            client.failNextNotifications = true;
            assertThrows(IOException.class, gateway::fetchSnapshot);

            client.failNextNotifications = false;
            gateway.fetchSnapshot();
            assertEquals(14, client.declaredEvents.size());
        } finally {
            gateway.shutdown();
        }
    }

    @Test
    void gatewayEmitsRunsRespondsAndEmitsStopBestEffortWithoutCallingStopCore() throws Exception {
        var client = new StubCoreClient();
        var gateway = new CompanionCoreGateway(() -> client);

        try {
            var payload = CompanionEvents.InteractionPayload.of(CompanionEvents.CLICK, null);
            List<UUID> runIds = gateway.emitEvent(CompanionEvents.CLICK, payload);
            assertEquals(1, runIds.size());
            assertEquals(CompanionEvents.CLICK, client.lastEmittedEvent);

            UUID started = gateway.runOperation("escoria.routines.SampleRoutine", "hello");
            assertEquals(client.fixedRunId, started);
            assertEquals("companion", client.lastCallerId);
            assertEquals("escoria.routines.SampleRoutine", client.lastRunOperation);

            UUID noticeId = UUID.randomUUID();
            gateway.respond(noticeId, "confirmed");
            assertEquals(noticeId, client.lastRespondedId);
            assertEquals("confirmed", client.lastResponseText);

            gateway.emitStopBestEffort(CompanionEvents.InteractionPayload.of(CompanionEvents.STOP, null));
            assertEquals(CompanionEvents.STOP, client.lastEmittedEvent);
            assertEquals(0, client.stopCoreCalls.get(), "Companion must never call CoreClient.stopCore()");
        } finally {
            gateway.shutdown();
        }
    }

    @Test
    void submitPollCoalescesOverlappingPollsAndStopsCleanlyAfterShutdown() throws Exception {
        var client = new StubCoreClient();
        var pollStarted = new CountDownLatch(1);
        var releasePoll = new CountDownLatch(1);
        var pollFinished = new CountDownLatch(1);
        client.onNotifications = () -> {
            pollStarted.countDown();
            try {
                releasePoll.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };

        var gateway = new CompanionCoreGateway(() -> client);
        var received = new AtomicReference<PollSnapshot>();
        try {
            assertTrue(gateway.submitPoll(snapshot -> {
                received.set(snapshot);
                pollFinished.countDown();
            }, err -> pollFinished.countDown()));

            assertTrue(pollStarted.await(5, TimeUnit.SECONDS));
            assertTrue(gateway.isPolling());
            assertFalse(gateway.submitPoll(s -> {}, e -> {}), "Overlapping poll must coalesce");

            releasePoll.countDown();
            assertTrue(pollFinished.await(5, TimeUnit.SECONDS));
            assertFalse(gateway.isPolling());
            assertEquals(1, received.get().notifications().size());
        } finally {
            gateway.shutdown();
        }
        assertTrue(gateway.isShutdown());
        assertFalse(gateway.submitPoll(s -> {}, e -> {}));
    }

    @Test
    void searchIndexRanksBlankTier1RoutinesDiacriticsCamelCaseAndPromptFallback() {
        List<Entry> menu = List.of(
            new Entry(EntryKind.MENU_ACTION, "appearance", "Appearance", "Customize body & eye", "", null, null),
            new Entry(EntryKind.MENU_ACTION, "messages", "Messages", "Open pending notices", "", null, null)
        );
        List<TriggerDTO> triggers = List.of(
            trigger("Anon Trigger", "companion.click", "escoria.routines.AnonRoutine", true),
            trigger("File Watcher Trigger", "fs.watch", "escoria.operations.FileOp", true),
            trigger("Disabled Companion", "companion.double_click", "escoria.routines.Hidden", false)
        );
        List<OperationDTO> operations = List.of(
            op("escoria.routines.AnonRoutine", "Anon Routine", "Runs anon task"),
            op("escoria.operations.NoteTaker", "Note Taker", "Internal op"),
            op("escoria.routines.NoteTaker", "Note Taker", "Owner routine"),
            op("escoria.routines.CafeResume", "Café Résumé", "myQuickAction helper")
        );

        // Blank query returns menu actions + enabled Companion-related triggers only
        List<Entry> blank = CompanionSearchIndex.rank("", menu, triggers, operations, 10);
        assertEquals(List.of("appearance", "messages"), blank.subList(0, 2).stream().map(Entry::id).toList());
        assertEquals(3, blank.size());
        assertEquals("Anon Trigger", blank.get(2).title());

        // "anon" matches configured trigger (Tier 1) ahead of Routine (Tier 2)
        List<Entry> anon = CompanionSearchIndex.rank("anon", menu, triggers, operations, 10);
        assertEquals(2, anon.size());
        assertEquals(EntryKind.CONFIGURED_TRIGGER, anon.get(0).kind());
        assertEquals(EntryKind.OPERATION, anon.get(1).kind());

        // Equal match: Routine outranks internal escoria.operations.*
        List<Entry> note = CompanionSearchIndex.rank("note taker", menu, triggers, operations, 10);
        assertEquals(2, note.size());
        assertEquals("escoria.routines.NoteTaker", note.get(0).id());
        assertEquals("escoria.operations.NoteTaker", note.get(1).id());

        // Diacritics and camelCase normalization
        assertEquals(
            "escoria.routines.CafeResume",
            CompanionSearchIndex.rank("cafe resume", menu, triggers, operations, 5).getFirst().id()
        );
        assertEquals(
            "escoria.routines.CafeResume",
            CompanionSearchIndex.rank("quick", menu, triggers, operations, 5).getFirst().id()
        );

        // Unrelated gibberish returns empty list for prompt fallback
        assertTrue(CompanionSearchIndex.rank("qzjxwvk", menu, triggers, operations, 5).isEmpty());
    }

    @Test
    void windowAssociationShortLabelAndCornerGeometry() {
        var window = new WindowAssociation(
            1L, 42L, "Very Long Project Window Title Exceeding Thirty Two Chars", "code.exe",
            100, 200, 900, 800
        );
        String label = window.shortLabel();
        assertEquals(32, label.length());
        assertTrue(label.endsWith("…"));

        var fallbackWindow = new WindowAssociation(2L, 43L, "   ", "notepad.exe", 0, 0, 400, 300);
        assertEquals("notepad.exe", fallbackWindow.shortLabel());

        assertArrayEquals(new double[] {100.0, 200.0}, window.nearestCorner(115.0, 210.0), 1e-9);
        assertArrayEquals(new double[] {900.0, 800.0}, window.nearestCorner(890.0, 795.0), 1e-9);
        assertTrue(window.isNearCorner(130.0, 240.0, 50.0));
        assertFalse(window.isNearCorner(500.0, 500.0, 50.0));
    }

    private static TriggerDTO trigger(String name, String eventName, String opClass, boolean enabled) {
        JsonNode config = JSON.createObjectNode().put("eventName", eventName);
        return new TriggerDTO(UUID.randomUUID(), "escoria.triggers.EventTrigger", name, opClass, null, config, enabled);
    }

    private static OperationDTO op(String className, String title, String description) {
        return new OperationDTO(className, title, description, null, null, List.of());
    }

    private static final class StubCoreClient extends CoreClient {
        final List<String> declaredEvents = new ArrayList<>();
        final AtomicInteger stopCoreCalls = new AtomicInteger();
        final UUID fixedRunId = UUID.randomUUID();
        volatile boolean failNextNotifications;
        volatile Runnable onNotifications = () -> {};
        volatile String lastEmittedEvent;
        volatile String lastRunOperation;
        volatile String lastCallerId;
        volatile UUID lastRespondedId;
        volatile String lastResponseText;

        @Override
        public void connect() {}

        @Override
        public void disconnect() {}

        @Override
        public void declareEvent(String name, String description) {
            declaredEvents.add(name);
        }

        @Override
        public List<Notification> getNotifications() throws IOException {
            onNotifications.run();
            if (failNextNotifications) {
                throw new IOException("Transient core disconnect");
            }
            return List.of(new Notification(UUID.randomUUID(), fixedRunId, "Hello", false, Instant.now()));
        }

        @Override
        public List<RunSummary> getSessionRunSummaries() {
            return List.of();
        }

        @Override
        public List<OperationDTO> getOperations() {
            return List.of();
        }

        @Override
        public List<TriggerDTO> getTriggers() {
            return List.of();
        }

        @Override
        public List<UUID> emitEvent(String eventName, Object payload) {
            lastEmittedEvent = eventName;
            return List.of(fixedRunId);
        }

        @Override
        public UUID run(String operationClass, Object input, String callerId) {
            lastRunOperation = operationClass;
            lastCallerId = callerId;
            return fixedRunId;
        }

        @Override
        public void respondNotification(UUID id, String answer) {
            lastRespondedId = id;
            lastResponseText = answer;
        }

        @Override
        public long stopCore() {
            stopCoreCalls.incrementAndGet();
            return 0L;
        }
    }
}
