package escoria.companion;

import escoria.protocol.CoreClient;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import escoria.protocol.TriggerDTO;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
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
    private final AtomicBoolean polling = new AtomicBoolean(false);
    private final AtomicBoolean stopEmitInFlight = new AtomicBoolean(false);

    private volatile boolean eventsDeclared;
    private volatile Catalog cachedCatalog;
    private volatile long lastCatalogRefreshNanos;

    /**
     * Lightweight poll snapshot returned by {@link #submitPoll} and {@link #fetchSnapshot()}.
     * Notifications and session Runs are fetched on every poll; Operations and Triggers are cached
     * and refreshed periodically or via {@link #submitRefreshCatalog}.
     */
    public record PollSnapshot(
        List<Notification> notifications,
        List<RunSummary> sessionRuns,
        List<TriggerDTO> triggers,
        List<OperationDTO> operations
    ) {
        public PollSnapshot {
            notifications = safeCopy(notifications);
            sessionRuns = safeCopy(sessionRuns);
            triggers = safeCopy(triggers);
            operations = safeCopy(operations);
        }
    }

    /** Cached catalog snapshot of discovered Operations and configured Triggers. */
    public record Catalog(List<OperationDTO> operations, List<TriggerDTO> triggers) {
        public Catalog {
            operations = safeCopy(operations);
            triggers = safeCopy(triggers);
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

    /** Refreshes discovered Operations and configured Triggers asynchronously from Core. */
    public boolean submitRefreshCatalog(
        BiConsumer<List<OperationDTO>, List<TriggerDTO>> onSuccess,
        Consumer<Throwable> onError
    ) {
        return submitTask(
            this::refreshCatalog,
            catalog -> {
                if (onSuccess != null) {
                    onSuccess.accept(catalog.operations(), catalog.triggers());
                }
            },
            onError
        );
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
        var clientHolder = new CoreClient[1];
        var thread = new Thread(() -> {
            try {
                CoreClient client = newClient();
                clientHolder[0] = client;
                client.connect();
                client.emitEvent(CompanionEvents.STOP, payload);
            } catch (Exception ignored) {
                // Best-effort shutdown emit: Core may already be unreachable.
            } finally {
                disconnectQuietly(clientHolder[0]);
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
                disconnectQuietly(clientHolder[0]);
                thread.interrupt();
            }
            stopEmitInFlight.set(false);
        }
    }

    /**
     * Connects a fresh {@link CoreClient}, declares Companion events if needed, polls notifications
     * and session Runs, refreshes the cached catalog when due, and disconnects cleanly.
     */
    public PollSnapshot fetchSnapshot() throws IOException {
        CoreClient client = newClient();
        Throwable primary = null;
        try {
            client.connect();
            if (!eventsDeclared) {
                for (CompanionEvents.EventSpec spec : CompanionEvents.all()) {
                    client.declareEvent(spec.name(), spec.description());
                }
                eventsDeclared = true;
            }

            List<Notification> notifications = safeCopy(client.getNotifications());
            List<RunSummary> sessionRuns = safeCopy(client.getSessionRunSummaries());

            Catalog catalog = cachedCatalog;
            long now = System.nanoTime();
            boolean refreshDue = catalog == null
                || (now - lastCatalogRefreshNanos) >= CATALOG_REFRESH_INTERVAL_NANOS;
            if (refreshDue) {
                catalog = new Catalog(client.getOperations(), client.getTriggers());
                cachedCatalog = catalog;
                lastCatalogRefreshNanos = now;
            }

            return new PollSnapshot(
                notifications,
                sessionRuns,
                catalog.triggers(),
                catalog.operations()
            );
        } catch (Throwable failure) {
            eventsDeclared = false;
            cachedCatalog = null;
            lastCatalogRefreshNanos = 0L;
            primary = failure;
            throw failure;
        } finally {
            disconnectCleanly(client, primary);
        }
    }

    /** Connects a fresh {@link CoreClient}, refreshes Operations and Triggers, and disconnects. */
    public Catalog refreshCatalog() throws IOException {
        CoreClient client = newClient();
        Throwable primary = null;
        try {
            client.connect();
            Catalog fresh = new Catalog(client.getOperations(), client.getTriggers());
            cachedCatalog = fresh;
            lastCatalogRefreshNanos = System.nanoTime();
            return fresh;
        } catch (Throwable failure) {
            eventsDeclared = false;
            primary = failure;
            throw failure;
        } finally {
            disconnectCleanly(client, primary);
        }
    }

    /** Connects a fresh {@link CoreClient}, emits one named event, and disconnects cleanly. */
    public List<UUID> emitEvent(String eventName, Object payload) throws IOException {
        Objects.requireNonNull(eventName, "eventName");
        CoreClient client = newClient();
        Throwable primary = null;
        try {
            client.connect();
            return safeCopy(client.emitEvent(eventName, payload));
        } catch (Throwable failure) {
            primary = failure;
            throw failure;
        } finally {
            disconnectCleanly(client, primary);
        }
    }

    /** Connects a fresh {@link CoreClient}, starts an Operation as {@code "companion"}, and disconnects. */
    public UUID runOperation(String operationClass, Object input) throws IOException {
        Objects.requireNonNull(operationClass, "operationClass");
        CoreClient client = newClient();
        Throwable primary = null;
        try {
            client.connect();
            return client.run(operationClass, input, CALLER_ID);
        } catch (Throwable failure) {
            primary = failure;
            throw failure;
        } finally {
            disconnectCleanly(client, primary);
        }
    }

    /** Connects a fresh {@link CoreClient}, fetches one {@link RunDTO}, and disconnects cleanly. */
    public RunDTO fetchRun(UUID runId) throws IOException {
        Objects.requireNonNull(runId, "runId");
        CoreClient client = newClient();
        Throwable primary = null;
        try {
            client.connect();
            return client.getRun(runId);
        } catch (Throwable failure) {
            primary = failure;
            throw failure;
        } finally {
            disconnectCleanly(client, primary);
        }
    }

    /** Connects a fresh {@link CoreClient}, sends an owner reply or dismissal, and disconnects cleanly. */
    public void respond(UUID notificationId, String replyOrNull) throws IOException {
        Objects.requireNonNull(notificationId, "notificationId");
        CoreClient client = newClient();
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
