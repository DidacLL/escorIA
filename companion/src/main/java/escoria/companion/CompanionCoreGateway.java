package escoria.companion;

import escoria.protocol.CoreClient;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Thread-safe background gateway encapsulating Core polling, event declaration/emission,
 * Operation execution, Run inspection, and notification replies for the Companion.
 *
 * <p>Callbacks are invoked on the gateway executor thread; JavaFX callers must marshal UI updates
 * onto the FX application thread. This gateway never stores or duplicates trigger-to-Operation
 * bindings and never invokes {@link CoreClient#stopCore()}.
 */
public final class CompanionCoreGateway {

    /** Caller identifier sent when the Companion starts an Operation directly. */
    public static final String CALLER_ID = "companion";

    private static final long CATALOG_REFRESH_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(10);
    private static final long STOP_EMIT_TIMEOUT_MS = 1000L;

    private final Supplier<CoreClient> clientFactory;
    private final ExecutorService executor;
    private final Object clientLock = new Object();
    private final AtomicBoolean polling = new AtomicBoolean(false);
    private final AtomicBoolean stopEmitInFlight = new AtomicBoolean(false);

    private volatile CoreClient persistentClient;
    private volatile boolean closed;
    private volatile boolean eventsDeclared;
    private volatile List<OperationDTO> cachedOperations;
    private volatile long lastCatalogRefreshNanos;

    /**
     * Lightweight poll snapshot returned by {@link #submitPoll} and {@link #fetchSnapshot()}.
     * Notifications and session Runs are fetched on every poll; Operations are cached
     * and refreshed periodically or via {@link #submitRefreshCatalog}.
     */
    public record PollSnapshot(
        List<Notification> notifications,
        List<RunSummary> sessionRuns,
        List<OperationDTO> operations
    ) {
        public PollSnapshot {
            notifications = safeCopy(notifications);
            sessionRuns = safeCopy(sessionRuns);
            operations = safeCopy(operations);
        }
    }

    /** Creates a gateway using {@link CoreClient#CoreClient()} and a single daemon worker thread. */
    public CompanionCoreGateway() {
        this(CoreClient::new);
    }

    /** Creates a gateway using the given {@link CoreClient} factory and a single daemon worker thread. */
    public CompanionCoreGateway(Supplier<CoreClient> clientFactory) {
        this(clientFactory, createDefaultExecutor());
    }

    CompanionCoreGateway(Supplier<CoreClient> clientFactory, ExecutorService executor) {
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
     * Submits an asynchronous poll if no poll is currently in flight and the gateway has not been
     * shut down.
     *
     * <p>Automatically declares {@link CompanionEvents#all()} once per Core connection and resets
     * declaration state if a connection fails so a Core restart re-declares them.
     */
    public boolean submitPoll(Consumer<PollSnapshot> onSuccess, Consumer<Throwable> onError) {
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

    /** Refreshes discovered Operations asynchronously from Core. */
    public boolean submitRefreshCatalog(
        Consumer<List<OperationDTO>> onSuccess,
        Consumer<Throwable> onError
    ) {
        return submitTask(this::refreshCatalog, onSuccess, onError);
    }

    /** Emits a named Core event with an optional plain Java payload asynchronously. */
    public boolean submitEmitEvent(
        String eventName,
        Object payload,
        Consumer<List<UUID>> onSuccess,
        Consumer<Throwable> onError
    ) {
        Objects.requireNonNull(eventName, "eventName");
        return submitTask(() -> emitEvent(eventName, payload), onSuccess, onError);
    }

    /** Starts an Operation by class name asynchronously with {@code callerId = "companion"}. */
    public boolean submitRunOperation(
        String operationClass,
        Object input,
        Consumer<UUID> onSuccess,
        Consumer<Throwable> onError
    ) {
        Objects.requireNonNull(operationClass, "operationClass");
        return submitTask(() -> runOperation(operationClass, input), onSuccess, onError);
    }

    /** Fetches a full {@link RunDTO} snapshot asynchronously by UUID. */
    public boolean submitFetchRun(
        UUID runId,
        Consumer<RunDTO> onSuccess,
        Consumer<Throwable> onError
    ) {
        Objects.requireNonNull(runId, "runId");
        return submitTask(() -> fetchRun(runId), onSuccess, onError);
    }

    /** Sends an owner reply (or {@code null} dismissal) for a pending notification asynchronously. */
    public boolean submitResponse(
        UUID notificationId,
        String replyOrNull,
        Runnable onSuccess,
        Consumer<Throwable> onError
    ) {
        Objects.requireNonNull(notificationId, "notificationId");
        return submitTask(
            () -> {
                respond(notificationId, replyOrNull);
                return null;
            },
            ignored -> {
                if (onSuccess != null) {
                    onSuccess.run();
                }
            },
            onError
        );
    }

    /**
     * Performs a synchronous bounded best-effort emission of {@link CompanionEvents#STOP} during
     * Companion shutdown. Never invokes {@link CoreClient#stopCore()} and swallows all failures.
     */
    public void emitStopBestEffort(Object payload) {
        if (!stopEmitInFlight.compareAndSet(false, true)) {
            return;
        }
        var clientHolder = new AtomicReference<CoreClient>();
        var thread = new Thread(() -> {
            try {
                CoreClient client = newClient();
                clientHolder.set(client);
                client.connect();
                client.emitEvent(CompanionEvents.STOP, payload);
            } catch (Exception ignored) {
                // Best-effort shutdown emit: Core may already be unreachable.
            } finally {
                disconnectQuietly(clientHolder.get());
            }
        }, "companion-core-stop");
        thread.setDaemon(true);
        thread.start();
        try {
            thread.join(STOP_EMIT_TIMEOUT_MS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            if (thread.isAlive()) {
                disconnectQuietly(clientHolder.get());
                thread.interrupt();
            }
            stopEmitInFlight.set(false);
        }
    }

    /**
     * Reuses the persistent {@link CoreClient} (connecting if needed), declares Companion events
     * if needed, polls notifications and session Runs, and refreshes the cached catalog when due.
     */
    public PollSnapshot fetchSnapshot() throws IOException {
        synchronized (clientLock) {
            CoreClient client = null;
            try {
                client = ensureConnected();
                if (!eventsDeclared) {
                    for (CompanionEvents.EventSpec spec : CompanionEvents.all()) {
                        client.declareEvent(spec.name(), spec.description());
                    }
                    eventsDeclared = true;
                }

                List<Notification> notifications = safeCopy(client.getNotifications());
                List<RunSummary> sessionRuns = safeCopy(client.getSessionRunSummaries());

                List<OperationDTO> operations = cachedOperations;
                long now = System.nanoTime();
                if (operations == null || (now - lastCatalogRefreshNanos) >= CATALOG_REFRESH_INTERVAL_NANOS) {
                    operations = safeCopy(client.getOperations());
                    cachedOperations = operations;
                    lastCatalogRefreshNanos = now;
                }

                return new PollSnapshot(notifications, sessionRuns, operations);
            } catch (IOException failure) {
                discardConnection(client, failure);
                throw failure;
            }
        }
    }

    /** Reuses the persistent {@link CoreClient} (connecting if needed) and refreshes Operations. */
    public List<OperationDTO> refreshCatalog() throws IOException {
        synchronized (clientLock) {
            CoreClient client = null;
            try {
                client = ensureConnected();
                List<OperationDTO> fresh = safeCopy(client.getOperations());
                cachedOperations = fresh;
                lastCatalogRefreshNanos = System.nanoTime();
                return fresh;
            } catch (IOException failure) {
                discardConnection(client, failure);
                throw failure;
            }
        }
    }

    /** A connection could not be established; the event request was never sent. */
    public static final class EventConnectionException extends IOException {
        private EventConnectionException(IOException cause) {
            super("Could not connect to Core before emitting event", cause);
        }
    }

    /** Reuses the persistent {@link CoreClient} (connecting if needed) and emits one named event. */
    public List<UUID> emitEvent(String eventName, Object payload) throws IOException {
        Objects.requireNonNull(eventName, "eventName");
        synchronized (clientLock) {
            CoreClient client;
            try {
                client = ensureConnected();
            } catch (IOException connectionFailure) {
                discardConnection(null, connectionFailure);
                throw new EventConnectionException(connectionFailure);
            }
            try {
                return safeCopy(client.emitEvent(eventName, payload));
            } catch (IOException failure) {
                discardConnection(client, failure);
                throw failure;
            }
        }
    }

    /** Reuses the persistent {@link CoreClient} (connecting if needed) and starts an Operation as {@code "companion"}. */
    public UUID runOperation(String operationClass, Object input) throws IOException {
        Objects.requireNonNull(operationClass, "operationClass");
        synchronized (clientLock) {
            CoreClient client = null;
            try {
                client = ensureConnected();
                return client.run(operationClass, input, CALLER_ID);
            } catch (IOException failure) {
                discardConnection(client, failure);
                throw failure;
            }
        }
    }

    /** Reuses the persistent {@link CoreClient} (connecting if needed) and fetches one {@link RunDTO}. */
    public RunDTO fetchRun(UUID runId) throws IOException {
        Objects.requireNonNull(runId, "runId");
        synchronized (clientLock) {
            CoreClient client = null;
            try {
                client = ensureConnected();
                return client.getRun(runId);
            } catch (IOException failure) {
                discardConnection(client, failure);
                throw failure;
            }
        }
    }

    /** Reuses the persistent {@link CoreClient} (connecting if needed) and sends an owner reply or dismissal. */
    public void respond(UUID notificationId, String replyOrNull) throws IOException {
        Objects.requireNonNull(notificationId, "notificationId");
        synchronized (clientLock) {
            CoreClient client = null;
            try {
                client = ensureConnected();
                client.respondNotification(notificationId, replyOrNull);
            } catch (IOException failure) {
                discardConnection(client, failure);
                throw failure;
            }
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

    /** Immediately stops accepting new work, interrupts any active worker task, and closes the persistent client. */
    public void shutdown() {
        closed = true;
        for (Runnable cancelled : executor.shutdownNow()) {
            if (cancelled instanceof PollTask) {
                polling.set(false);
            }
        }
        CoreClient client = persistentClient;
        persistentClient = null;
        disconnectQuietly(client);
    }

    private CoreClient ensureConnected() throws IOException {
        CoreClient client = persistentClient;
        if (client == null) {
            if (closed) {
                throw new IOException("Gateway is shut down");
            }
            client = newClient();
            try {
                client.connect();
            } catch (IOException | RuntimeException | Error failure) {
                disconnectQuietly(client);
                throw failure;
            }
            persistentClient = client;
            if (closed) {
                persistentClient = null;
                disconnectQuietly(client);
                throw new IOException("Gateway is shut down");
            }
        }
        return client;
    }

    private void discardConnection(CoreClient failedClient, Throwable primary) {
        if (failedClient != null && persistentClient == failedClient) {
            persistentClient = null;
        }
        eventsDeclared = false;
        cachedOperations = null;
        lastCatalogRefreshNanos = 0L;
        if (failedClient != null) {
            try {
                failedClient.disconnect();
            } catch (IOException | RuntimeException | Error closeFailure) {
                if (primary != null) {
                    primary.addSuppressed(closeFailure);
                }
            }
        }
    }

    private CoreClient newClient() {
        return Objects.requireNonNull(clientFactory.get(), "clientFactory returned null");
    }

    private <T> boolean submitTask(
        IoTask<T> action,
        Consumer<T> onSuccess,
        Consumer<Throwable> onError
    ) {
        if (executor.isShutdown()) {
            return false;
        }
        try {
            executor.execute(() -> {
                T result = null;
                Throwable failure = null;
                try {
                    result = action.run();
                } catch (Exception error) {
                    failure = error;
                }
                if (failure == null) {
                    if (onSuccess != null) {
                        onSuccess.accept(result);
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

    private static <T> List<T> safeCopy(List<T> items) {
        return items == null ? List.of() : List.copyOf(items);
    }

    private static void disconnectQuietly(CoreClient client) {
        if (client == null) {
            return;
        }
        try {
            client.disconnect();
        } catch (Exception ignored) {
            // Best-effort cleanup.
        }
    }

    @FunctionalInterface
    private interface IoTask<T> {
        T run() throws IOException;
    }

    private final class PollTask implements Runnable {
        private final Consumer<PollSnapshot> onSuccess;
        private final Consumer<Throwable> onError;

        private PollTask(Consumer<PollSnapshot> onSuccess, Consumer<Throwable> onError) {
            this.onSuccess = onSuccess;
            this.onError = onError;
        }

        @Override
        public void run() {
            PollSnapshot snapshot = null;
            Throwable failure = null;
            try {
                snapshot = fetchSnapshot();
            } catch (Exception error) {
                failure = error;
            } finally {
                polling.set(false);
            }
            if (failure == null) {
                if (onSuccess != null) {
                    onSuccess.accept(snapshot);
                }
            } else if (onError != null) {
                onError.accept(failure);
            }
        }
    }
}
