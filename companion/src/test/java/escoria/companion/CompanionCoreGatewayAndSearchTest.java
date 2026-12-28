package escoria.companion;

import escoria.companion.CompanionCoreGateway.PollSnapshot;
import escoria.companion.CompanionSearchIndex.Entry;
import escoria.companion.CompanionSearchIndex.EntryKind;
import escoria.protocol.CoreClient;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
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
            gateway.refreshCatalog();
            gateway.emitEvent(CompanionEvents.CLICK, null);
            gateway.runOperation("escoria.routines.SampleRoutine", "hello");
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
    void fullRunReadDoesNotBlockInteractionAndPoll() throws Exception {
        var resultClient = new StubCoreClient();
        var interactionClient = new StubCoreClient();
        var resultStarted = new CountDownLatch(1);
        var releaseResult = new CountDownLatch(1);
        var pollFinished = new CountDownLatch(1);
        var eventFinished = new CountDownLatch(1);
        var resultFinished = new CountDownLatch(1);
        var failure = new AtomicReference<Throwable>();
        resultClient.onRun = () -> {
            resultStarted.countDown();
            try {
                releaseResult.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        };
        var factoryCalls = new AtomicInteger();
        var gateway = new CompanionCoreGateway(() ->
            factoryCalls.getAndIncrement() == 0 ? resultClient : interactionClient);
        try {
            assertTrue(gateway.submitFetchRun(UUID.randomUUID(), run -> resultFinished.countDown(), failure::set));
            assertTrue(resultStarted.await(5, TimeUnit.SECONDS));
            assertTrue(gateway.submitEmitEvent(CompanionEvents.CLICK, null,
                ids -> eventFinished.countDown(), failure::set));
            assertTrue(gateway.submitPoll(snapshot -> pollFinished.countDown(), failure::set));
            assertTrue(eventFinished.await(5, TimeUnit.SECONDS));
            assertTrue(pollFinished.await(5, TimeUnit.SECONDS));
            assertEquals(1L, resultFinished.getCount());
            releaseResult.countDown();
            assertTrue(resultFinished.await(5, TimeUnit.SECONDS));
            assertNull(failure.get());
        } finally {
            releaseResult.countDown();
            gateway.shutdown();
        }
        assertEquals(2, factoryCalls.get());
    }

    @Test
    void searchIndexWideningUsesActualMenuActionsAndDiscoveredOperations() {
        List<Entry> menu = List.of(
            new Entry(EntryKind.MENU_ACTION, "appearance", "Appearance", "Customize body & eye", "", null),
            new Entry(EntryKind.MENU_ACTION, "messages", "Messages", "Open pending notices", "", null)
        );
        List<OperationDTO> operations = List.of(
            op("owner.AnonRoutine", "Anon Routine", "Runs anon task"),
            op("escoria.operations.Appearance", "Appearance", "Another Operation"),
            op("owner.CafeResume", "Caf\u00e9 R\u00e9sum\u00e9", "myQuickAction helper")
        );

        assertTrue(CompanionSearchIndex.rank("", menu, operations, 10).isEmpty());
        List<Entry> appearance = CompanionSearchIndex.rank("appearance", menu, operations, 10);
        assertEquals(List.of(EntryKind.MENU_ACTION), appearance.stream().map(Entry::kind).toList());

        List<Entry> anon = CompanionSearchIndex.rank("anon", menu, operations, 10);
        assertEquals(1, anon.size());
        assertEquals("owner.AnonRoutine", anon.getFirst().id());
        assertEquals(EntryKind.OPERATION, anon.getFirst().kind());
        assertEquals("owner.CafeResume", CompanionSearchIndex.rank("cafe resume", menu, operations, 5).getFirst().id());
        assertEquals("owner.CafeResume", CompanionSearchIndex.rank("quick", menu, operations, 5).getFirst().id());
        assertTrue(CompanionSearchIndex.rank("qzjxwvk", menu, operations, 5).isEmpty());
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

    private static OperationDTO op(String className, String title, String description) {
        return new OperationDTO(className, title, description, null, null, List.of());
    }

    private static final class StubCoreClient extends CoreClient {
        final List<String> declaredEvents = new ArrayList<>();
        final AtomicInteger connectCalls = new AtomicInteger();
        final AtomicInteger disconnectCalls = new AtomicInteger();
        final AtomicInteger stopCoreCalls = new AtomicInteger();
        final UUID fixedRunId = UUID.randomUUID();
        volatile boolean failNextNotifications;
        volatile boolean failConnection;
        volatile boolean failEmission;
        volatile Runnable onNotifications = () -> {};
        volatile Runnable onRun = () -> {};
        volatile String lastEmittedEvent;
        volatile String lastRunOperation;
        volatile String lastCallerId;
        volatile UUID lastRespondedId;
        volatile String lastResponseText;

        @Override
        public void connect() throws IOException {
            connectCalls.incrementAndGet();
            if (failConnection) throw new IOException("No Core connection");
        }

        @Override
        public void disconnect() {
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
        public RunDTO getRun(UUID id) {
            onRun.run();
            return null;
        }

        @Override
        public List<RunSummary> getActiveRunSummaries() {
            return List.of();
        }

        @Override
        public List<OperationDTO> getOperations() {
            return List.of();
        }

        @Override
        public List<UUID> emitEvent(String eventName, Object payload) throws IOException {
            lastEmittedEvent = eventName;
            if (failEmission) throw new IOException("Core response missing");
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
