package escoria.companion;

import escoria.companion.CompanionCoreGateway.PollSnapshot;
import escoria.companion.CompanionSearchIndex.Entry;
import escoria.companion.CompanionSearchIndex.EntryKind;
import escoria.protocol.CoreClient;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.TriggerDTO;
import escoria.protocol.RunSummary;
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
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompanionCoreGatewayAndSearchTest {

    @Test
    void gatewayDeclaresEventsOncePerConnectionAndRedeclaratesAfterTransientIoFailure() throws Exception {
        var client = new StubCoreClient();
        var gateway = new CompanionCoreGateway(() -> client);

        try {
            PollSnapshot first = gateway.fetchSnapshot();
            assertEquals(CompanionEvents.all().size(), client.declaredEvents.size());
            assertEquals(CompanionEvents.all().size(), client.declaredEvents.size());
            assertEquals(1, first.notifications().size());

            // Second poll reuses cached event declaration state without re-declaring
            gateway.fetchSnapshot();
            assertEquals(CompanionEvents.all().size(), client.declaredEvents.size());

            // Transient IOException resets declaration state
            client.failNextNotifications = true;
            assertThrows(IOException.class, gateway::fetchSnapshot);

            client.failNextNotifications = false;
            gateway.fetchSnapshot();
            assertEquals(2 * CompanionEvents.all().size(), client.declaredEvents.size());
        } finally {
            gateway.shutdown();
        }
    }

    @Test
    void gatewayReusesPersistentClientAcrossPollsAndCallsAndReconnectsAfterIoFailure() throws Exception {
        var client = new StubCoreClient();
        var factoryCalls = new AtomicInteger();
        var gateway = new CompanionCoreGateway(() -> {
            factoryCalls.incrementAndGet();
            return client;
        });

        try {
            gateway.fetchSnapshot();
            gateway.fetchSnapshot();
            assertEquals(0, client.triggerReads.get());
            var assignments = gateway.getSearchActions();
            assertEquals(List.of(client.assignedId), assignments.stream().map(TriggerDTO::id).toList());
            assertEquals(1, client.triggerReads.get());
            gateway.emitEvent(CompanionEvents.CLICK, null);
            gateway.fireTrigger(client.assignedId, null);
            gateway.respond(UUID.randomUUID(), "ok");

            assertEquals(1, factoryCalls.get(), "Persistent client should be created once");
            assertEquals(1, client.connectCalls.get(), "Persistent client should connect once");
            assertEquals(0, client.disconnectCalls.get(), "Healthy persistent client should stay connected");

            client.failNextNotifications = true;
            assertThrows(IOException.class, gateway::fetchSnapshot);
            assertEquals(1, client.disconnectCalls.get(), "Failed client should be disconnected");

            client.failNextNotifications = false;
            gateway.fetchSnapshot();
            assertEquals(2, factoryCalls.get(), "Gateway should create a fresh client after I/O failure");
            assertEquals(2, client.connectCalls.get(), "Gateway should reconnect after I/O failure");

            // Application-level Core errors keep the healthy persistent socket open.
            client.failNextRunWithApplicationError = true;
            assertThrows(IllegalStateException.class, () -> gateway.fireTrigger(client.assignedId, null));
            assertEquals(1, client.disconnectCalls.get(), "Application error must not tear down healthy socket");
            client.failNextRunWithApplicationError = false;
            gateway.fetchSnapshot();
            assertEquals(2, factoryCalls.get(), "Persistent client should still be reused after application error");
        } finally {
            gateway.shutdown();
        }
        assertEquals(2, client.disconnectCalls.get(), "Shutdown should disconnect the persistent client");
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

            UUID started = gateway.fireTrigger(client.assignedId, payload);
            assertEquals(client.fixedRunId, started);
            assertEquals(client.assignedId, client.lastFiredTrigger);
            assertEquals(payload, client.lastTriggerPayload);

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
    void eventDeliveryFailureDistinguishesUnsentRequestFromUnconfirmedResult() throws Exception {
        var client = new StubCoreClient();
        var gateway = new CompanionCoreGateway(() -> client);
        try {
            client.failConnection = true;
            assertThrows(CompanionCoreGateway.EventConnectionException.class,
                () -> gateway.emitEvent(CompanionEvents.STARTUP, null));
            assertNull(client.lastEmittedEvent);

            client.failConnection = false;
            client.failEmission = true;
            IOException unconfirmed = assertThrows(IOException.class,
                () -> gateway.emitEvent(CompanionEvents.STARTUP, null));
            assertFalse(unconfirmed instanceof CompanionCoreGateway.EventConnectionException);
            assertEquals(CompanionEvents.STARTUP, client.lastEmittedEvent);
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
    void searchFindsOwnerNamedBindingsAndMenuActions() {
        List<Entry> menu = List.of(
            new Entry(EntryKind.MENU_ACTION, "appearance", "Appearance", "Customize body & eye", "", null),
            new Entry(EntryKind.MENU_ACTION, "messages", "Messages", "Open pending notices", "", null),
            new Entry(EntryKind.MENU_ACTION, "dashboard", "Open Dashboard",
                "Control panel, triggers & Routine authoring", "dashboard settings triggers routines control panel", null)
        );
        var anon = assignment(UUID.randomUUID(), "Anon Routine", CompanionEvents.SEARCH_ACTION, true);
        var cafe = assignment(UUID.randomUUID(), "Café Résumé", CompanionEvents.SEARCH_ACTION, true);
        List<TriggerDTO> assignments = List.of(anon, cafe);

        assertTrue(CompanionSearchIndex.rank("", menu, assignments, 10).isEmpty());
        List<Entry> appearance = CompanionSearchIndex.rank("appearance", menu, assignments, 10);
        assertEquals(List.of(EntryKind.MENU_ACTION), appearance.stream().map(Entry::kind).toList());

        List<Entry> matches = CompanionSearchIndex.rank("anon", menu, assignments, 10);
        assertEquals(1, matches.size());
        assertEquals(anon.id(), matches.getFirst().triggerId());
        assertEquals(EntryKind.ASSIGNED_ROUTINE, matches.getFirst().kind());
        assertEquals(anon.id(), CompanionSearchIndex.rank("routine", menu, assignments, 5).getFirst().triggerId());
        assertEquals(cafe.id(), CompanionSearchIndex.rank("cafe resume", menu, assignments, 5).getFirst().triggerId());
        assertTrue(CompanionSearchIndex.rank("qzjxwvk", menu, assignments, 5).isEmpty());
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

    private static TriggerDTO assignment(UUID id, String name, String eventName, boolean enabled) {
        var config = JsonMapper.builder().build().createObjectNode().put("eventName", eventName);
        return new TriggerDTO(id, "escoria.core.EventTrigger", name, "owner.SampleRoutine", null, config, enabled);
    }

    private static final class StubCoreClient extends CoreClient {
        final List<String> declaredEvents = new ArrayList<>();
        final AtomicInteger connectCalls = new AtomicInteger();
        final AtomicInteger disconnectCalls = new AtomicInteger();
        final AtomicInteger stopCoreCalls = new AtomicInteger();
        final UUID fixedRunId = UUID.randomUUID();
        final UUID assignedId = UUID.randomUUID();
        final AtomicInteger triggerReads = new AtomicInteger();
        volatile boolean failNextNotifications;
        volatile boolean failConnection;
        volatile boolean failEmission;
        volatile boolean failNextRunWithApplicationError;
        volatile boolean connected;
        volatile Runnable onNotifications = () -> {};
        volatile String lastEmittedEvent;
        volatile UUID lastFiredTrigger;
        volatile Object lastTriggerPayload;
        volatile UUID lastRespondedId;
        volatile String lastResponseText;

        @Override
        public void connect() throws IOException {
            connectCalls.incrementAndGet();
            if (failConnection) throw new IOException("No Core connection");
            connected = true;
        }

        @Override
        public boolean isConnected() {
            return connected;
        }

        @Override
        public void disconnect() {
            connected = false;
            disconnectCalls.incrementAndGet();
        }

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
        public List<RunSummary> getActiveRunSummaries() {
            return List.of();
        }

        @Override
        public List<OperationDTO> getOperations() {
            throw new AssertionError("Companion must not read the Operation catalogue");
        }

        @Override
        public List<TriggerDTO> getTriggers() {
            triggerReads.incrementAndGet();
            return List.of(assignment(assignedId, "Anon Routine", CompanionEvents.SEARCH_ACTION, true),
                assignment(UUID.randomUUID(), "Disabled action", CompanionEvents.SEARCH_ACTION, false),
                assignment(UUID.randomUUID(), "Click action", CompanionEvents.CLICK, true));
        }

        @Override
        public List<UUID> emitEvent(String eventName, Object payload) throws IOException {
            lastEmittedEvent = eventName;
            if (failEmission) throw new IOException("Core response missing");
            return List.of(fixedRunId);
        }

        @Override
        public UUID fireTrigger(UUID id, Object payload) {
            if (failNextRunWithApplicationError) {
                throw new IllegalStateException("Trigger unavailable: " + id);
            }
            lastFiredTrigger = id;
            lastTriggerPayload = payload;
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
