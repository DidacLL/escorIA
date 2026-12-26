package escoria.companion;

import escoria.protocol.CoreClient;
import escoria.protocol.Notification;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Thread-safe gateway encapsulating background Core notification polling and owner reply/dismiss
 * requests for the Companion.
 *
 * <p>Callbacks are invoked directly on the gateway executor thread; JavaFX callers should marshal
 * UI updates onto the FX application thread (for example via {@code Platform.runLater}).
 */
public final class CoreNoticeGateway {

    private final Supplier<CoreClient> clientFactory;
    private final ExecutorService executor;
    private final AtomicBoolean polling = new AtomicBoolean(false);

    /** Creates a gateway using {@link CoreClient#CoreClient()} and a single daemon worker thread. */
    public CoreNoticeGateway() {
        this(CoreClient::new);
    }

    /** Creates a gateway using the given {@link CoreClient} factory and a single daemon worker thread. */
    public CoreNoticeGateway(Supplier<CoreClient> clientFactory) {
        this(clientFactory, createDefaultExecutor());
    }

    CoreNoticeGateway(Supplier<CoreClient> clientFactory, ExecutorService executor) {
        this.clientFactory = Objects.requireNonNull(clientFactory, "clientFactory");
        this.executor = Objects.requireNonNull(executor, "executor");
    }

    private static ExecutorService createDefaultExecutor() {
        return Executors.newSingleThreadExecutor(runnable -> {
            var thread = new Thread(runnable, "companion-core");
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * Submits an asynchronous notification poll if no poll is currently in flight and the gateway
     * has not been shut down.
     *
     * @param onSuccess optional callback invoked with the fetched notifications on success
     * @param onError   optional callback invoked if polling fails
     * @return {@code true} if the poll task was accepted; {@code false} if a poll is already in
     *     flight or the gateway has been shut down
     */
    public boolean submitPoll(Consumer<List<Notification>> onSuccess, Consumer<Throwable> onError) {
        if (executor.isShutdown()) {
            return false;
        }
        if (!polling.compareAndSet(false, true)) {
            return false;
        }
        try {
            executor.execute(new PollTask(onSuccess, onError));
            return true;
        } catch (RejectedExecutionException rejected) {
            polling.set(false);
            return false;
        }
    }

    /**
     * Submits an asynchronous reply (or dismissal when {@code replyOrNull} is {@code null}) for a
     * pending notification.
     *
     * @param notificationId identifier of the pending notification
     * @param replyOrNull    owner reply text, or {@code null} to dismiss
     * @param onSuccess      optional callback invoked after Core acknowledges the response
     * @param onError        optional callback invoked if sending the response fails
     * @return {@code true} if the response task was accepted; {@code false} if the gateway has
     *     been shut down
     */
    public boolean submitResponse(
        UUID notificationId,
        String replyOrNull,
        Runnable onSuccess,
        Consumer<Throwable> onError
    ) {
        Objects.requireNonNull(notificationId, "notificationId");
        if (executor.isShutdown()) {
            return false;
        }
        try {
            executor.execute(() -> {
                Throwable failure = null;
                try {
                    respond(notificationId, replyOrNull);
                } catch (Exception error) {
                    failure = error;
                }
                if (failure == null) {
                    if (onSuccess != null) {
                        onSuccess.run();
                    }
                } else if (onError != null) {
                    onError.accept(failure);
                }
            });
            return true;
        } catch (RejectedExecutionException rejected) {
            return false;
        }
    }

    /** Connects a fresh {@link CoreClient}, fetches pending notifications, and disconnects cleanly. */
    public List<Notification> fetchNotifications() throws IOException {
        CoreClient client = Objects.requireNonNull(clientFactory.get(), "clientFactory returned null");
        Throwable primary = null;
        try {
            client.connect();
            List<Notification> pending = client.getNotifications();
            return pending == null ? List.of() : List.copyOf(pending);
        } catch (Throwable failure) {
            primary = failure;
            throw failure;
        } finally {
            disconnectCleanly(client, primary);
        }
    }

    /**
     * Connects a fresh {@link CoreClient}, sends an owner reply (or {@code null} dismissal), and
     * disconnects cleanly.
     */
    public void respond(UUID notificationId, String replyOrNull) throws IOException {
        Objects.requireNonNull(notificationId, "notificationId");
        CoreClient client = Objects.requireNonNull(clientFactory.get(), "clientFactory returned null");
        Throwable primary = null;
        try {
            client.connect();
            client.respondNotification(notificationId, replyOrNull);
        } catch (Throwable failure) {
            primary = failure;
            throw failure;
        } finally {
            disconnectCleanly(client, primary);
        }
    }

    /** Returns {@code true} while a poll task is queued or executing. */
    public boolean isPolling() {
        return polling.get();
    }

    /** Returns {@code true} once {@link #shutdown()} has been requested. */
    public boolean isShutdown() {
        return executor.isShutdown();
    }

    /** Immediately stops accepting new work and interrupts any active worker task. */
    public void shutdown() {
        for (Runnable cancelled : executor.shutdownNow()) {
            if (cancelled instanceof PollTask) {
                polling.set(false);
            }
        }
    }

    private static void disconnectCleanly(CoreClient client, Throwable primary) throws IOException {
        try {
            client.disconnect();
        } catch (IOException | RuntimeException | Error closeFailure) {
            if (primary != null) {
                primary.addSuppressed(closeFailure);
            } else {
                throw closeFailure;
            }
        }
    }

    private final class PollTask implements Runnable {
        private final Consumer<List<Notification>> onSuccess;
        private final Consumer<Throwable> onError;

        private PollTask(Consumer<List<Notification>> onSuccess, Consumer<Throwable> onError) {
            this.onSuccess = onSuccess;
            this.onError = onError;
        }

        @Override
        public void run() {
            List<Notification> pending = null;
            Throwable failure = null;
            try {
                pending = fetchNotifications();
            } catch (Exception error) {
                failure = error;
            } finally {
                polling.set(false);
            }
            if (failure == null) {
                if (onSuccess != null) {
                    onSuccess.accept(pending);
                }
            } else if (onError != null) {
                onError.accept(failure);
            }
        }
    }
}
