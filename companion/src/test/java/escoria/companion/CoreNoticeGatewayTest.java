package escoria.companion;

import escoria.protocol.CoreClient;
import escoria.protocol.Notification;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreNoticeGatewayTest {

    private static final class StubCoreClient extends CoreClient {
        boolean failOnConnect;
        boolean failOnGetNotifications;
        boolean failOnRespond;
        CountDownLatch getNotificationsGate;
        CountDownLatch getNotificationsEntered;

        final AtomicInteger connectCalls = new AtomicInteger();
        final AtomicInteger disconnectCalls = new AtomicInteger();
        final List<Notification> notifications = new ArrayList<>();
        final List<UUID> respondedIds = new ArrayList<>();
        final List<String> respondedReplies = new ArrayList<>();

        @Override
        public void connect() throws IOException {
            connectCalls.incrementAndGet();
            if (failOnConnect) {
                throw new IOException("Core unreachable");
            }
        }

        @Override
        public void disconnect() throws IOException {
            disconnectCalls.incrementAndGet();
        }

        @Override
        public List<Notification> getNotifications() throws IOException {
            if (getNotificationsEntered != null) {
                getNotificationsEntered.countDown();
            }
            if (getNotificationsGate != null) {
                try {
                    getNotificationsGate.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            if (failOnGetNotifications) {
                throw new IOException("Read failed");
            }
            return notifications;
        }

        @Override
        public void respondNotification(UUID id, String answer) throws IOException {
            if (failOnRespond) {
                throw new IOException("Respond failed");
            }
            respondedIds.add(id);
            respondedReplies.add(answer);
        }
    }

    @Test
    void fetchesOneWayAndReplyNotificationsAndSubmitsRepliesAndDismissals() throws Exception {
        var client = new StubCoreClient();
        var noticeId = UUID.randomUUID();
        var questionId = UUID.randomUUID();
        var oneWay = new Notification(noticeId, UUID.randomUUID(), "Run finished", false, Instant.now());
        var question = new Notification(questionId, UUID.randomUUID(), "Approve step?", true, Instant.now());
        client.notifications.add(oneWay);
        client.notifications.add(question);

        var gateway = new CoreNoticeGateway(() -> client);
        try {
            var pollResult = new CompletableFuture<List<Notification>>();
            assertTrue(gateway.submitPoll(pollResult::complete, pollResult::completeExceptionally));
            List<Notification> fetched = pollResult.get(5, TimeUnit.SECONDS);
            assertEquals(List.of(oneWay, question), fetched);
            assertEquals(1, client.connectCalls.get());
            assertEquals(1, client.disconnectCalls.get());

            var replyDone = new CompletableFuture<Void>();
            assertTrue(gateway.submitResponse(questionId, "answer",
                () -> replyDone.complete(null), replyDone::completeExceptionally));
            replyDone.get(5, TimeUnit.SECONDS);

            var dismissDone = new CompletableFuture<Void>();
            assertTrue(gateway.submitResponse(noticeId, null,
                () -> dismissDone.complete(null), dismissDone::completeExceptionally));
            dismissDone.get(5, TimeUnit.SECONDS);

            assertEquals(List.of(questionId, noticeId), client.respondedIds);
            assertEquals(2, client.respondedReplies.size());
            assertEquals("answer", client.respondedReplies.get(0));
            assertNull(client.respondedReplies.get(1));
            assertEquals(3, client.connectCalls.get());
            assertEquals(3, client.disconnectCalls.get());
        } finally {
            gateway.shutdown();
        }
    }

    @Test
    void propagatesConnectAndReadIoExceptionsWhileStillDisconnectingCleanly() throws Exception {
        var connectFailClient = new StubCoreClient();
        connectFailClient.failOnConnect = true;
        var gateway = new CoreNoticeGateway(() -> connectFailClient);
        try {
            assertThrows(IOException.class, gateway::fetchNotifications);
            assertEquals(1, connectFailClient.disconnectCalls.get());

            var errorFuture = new CompletableFuture<Throwable>();
            assertTrue(gateway.submitPoll(list -> errorFuture.complete(null), errorFuture::complete));
            Throwable thrown = errorFuture.get(5, TimeUnit.SECONDS);
            assertInstanceOf(IOException.class, thrown);
            assertEquals("Core unreachable", thrown.getMessage());
            assertEquals(2, connectFailClient.disconnectCalls.get());
        } finally {
            gateway.shutdown();
        }

        var readFailClient = new StubCoreClient();
        readFailClient.failOnGetNotifications = true;
        var gateway2 = new CoreNoticeGateway(() -> readFailClient);
        try {
            assertThrows(IOException.class, gateway2::fetchNotifications);
            assertEquals(1, readFailClient.connectCalls.get());
            assertEquals(1, readFailClient.disconnectCalls.get());
        } finally {
            gateway2.shutdown();
        }
    }

    @Test
    void deduplicatesInFlightPollAndHandlesShutdownRejectionSafely() throws Exception {
        var client = new StubCoreClient();
        client.getNotificationsEntered = new CountDownLatch(1);
        client.getNotificationsGate = new CountDownLatch(1);

        var gateway = new CoreNoticeGateway(() -> client);
        var firstDone = new CompletableFuture<List<Notification>>();
        try {
            assertTrue(gateway.submitPoll(firstDone::complete, firstDone::completeExceptionally));
            assertTrue(client.getNotificationsEntered.await(5, TimeUnit.SECONDS));
            assertTrue(gateway.isPolling());

            // Second poll while first is still executing must be deduplicated
            assertFalse(gateway.submitPoll(list -> {}, err -> {}));

            client.getNotificationsGate.countDown();
            firstDone.get(5, TimeUnit.SECONDS);
            assertFalse(gateway.isPolling());
        } finally {
            client.getNotificationsGate.countDown();
            gateway.shutdown();
        }

        assertTrue(gateway.isShutdown());
        assertFalse(gateway.submitPoll(list -> {}, err -> {}));
        assertFalse(gateway.submitResponse(UUID.randomUUID(), "late", () -> {}, err -> {}));
    }

    @Test
    void handlesRacedRejectedExecutionExceptionWithoutLeakingPollingFlag() {
        var client = new StubCoreClient();
        var rejectCalls = new AtomicBoolean(false);
        ExecutorService racyExecutor = new AbstractExecutorService() {
            private volatile boolean shutdown;

            @Override
            public void shutdown() {
                shutdown = true;
            }

            @Override
            public List<Runnable> shutdownNow() {
                shutdown = true;
                return List.of();
            }

            @Override
            public boolean isShutdown() {
                return shutdown;
            }

            @Override
            public boolean isTerminated() {
                return shutdown;
            }

            @Override
            public boolean awaitTermination(long timeout, TimeUnit unit) {
                return true;
            }

            @Override
            public void execute(Runnable command) {
                if (rejectCalls.get()) {
                    throw new RejectedExecutionException("raced shutdown");
                }
                command.run();
            }
        };

        var gateway = new CoreNoticeGateway(() -> client, racyExecutor);
        rejectCalls.set(true);

        assertFalse(gateway.submitPoll(list -> {}, err -> {}));
        assertFalse(gateway.isPolling(), "polling flag must reset when RejectedExecutionException occurs");
        assertFalse(gateway.submitResponse(UUID.randomUUID(), "answer", () -> {}, err -> {}));
    }
}
