package escoria.core;

import java.lang.reflect.Constructor;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import escoria.protocol.RunSummaryUpdate;

/**
 * Manages Run threads, the in-memory session Run map, caller attribution and startup recovery.
 *
 * <p>Each Run executes on a pooled daemon platform thread under OS scheduling, with its UUID
 * bound to {@link #CURRENT_RUN} (Java 25 {@link ScopedValue}) so nested {@code core.run(...)}
 * calls automatically record the enclosing Run's UUID as {@code callerId} without touching
 * {@link Operation} or {@link Core#run}'s public API.
 *
 * <p>Active Runs (and finished Runs whose asynchronous SQLite write is still in flight) stay in
 * {@code runs}; once persistence succeeds, the heavy {@code Run} is released from {@code runs}
 * while its lightweight {@link RunSummary} remains in {@code sessionSummaries} so summary polls
 * never hit SQLite and historical inspections fall back cleanly to SQLite.
 */
class RunExecutor {

    private static final Logger logger = Logger.getLogger(RunExecutor.class.getName());
    static final Duration DEFAULT_SHUTDOWN_TIMEOUT = Duration.ofSeconds(10);

    // Immutable, auto-scoped binding of the Run currently executing on a Run thread.
    private static final ScopedValue<UUID> CURRENT_RUN = ScopedValue.newInstance();

    private final Core core;

    private final AtomicLong threadCounter = new AtomicLong();
    private final ExecutorService pool = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "escoria-run-" + threadCounter.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });

    private final Map<Class<?>, Constructor<?>> constructors = new ConcurrentHashMap<>();

    // Active Runs (and finished Runs awaiting asynchronous SQLite persistence).
    private final Map<UUID, Run> runs = new ConcurrentHashMap<>();

    private final Object admissionLock = new Object();
    private volatile boolean accepting = true;
    private volatile boolean acceptingExternal = true;

    // Each Run has one latest revision. Updating the revision moves it to the end of the ordered
    // summary index, so an observation cursor only visits changed Runs.
    private final Object summaryLock = new Object();
    private final Map<UUID, Long> summaryRevisions = new HashMap<>();
    private final NavigableMap<Long, RunSummary> sessionSummaries = new TreeMap<>();
    private final Map<UUID, RunSummary> activeSummaries = new HashMap<>();
    private long revision;

    RunExecutor(Core core) {
        this.core = core;
    }

    /** Constructs a fresh instance of {@code type} via its {@code (Core)} constructor and runs it. */
    <I, O> Run run(Class<? extends Operation<I, O>> type, I input) {
        requireAdmission();
        return start(new Run(constructOperation(type), input, currentCaller()), true);
    }

    /** Starts a new Run on an existing Operation instance, attributing any enclosing Run as caller. */
    <I, O> Run run(Operation<I, O> operation, I input) {
        requireAdmission();
        return start(new Run(operation, input, currentCaller()), false);
    }

    /** Untyped entry point used by {@link CoreEndpoints} after decoding JSON input to the concrete class. */
    Run runRaw(Class<? extends Operation<?, ?>> type, Object input, String callerId) {
        requireAdmission();
        String caller = callerId == null || callerId.isBlank() ? null : callerId;
        return start(new Run(constructOperation(type), input, caller), true);
    }

    private String currentCaller() {
        return CURRENT_RUN.isBound() ? CURRENT_RUN.get().toString() : null;
    }

    /** Returns the UUID of the Run executing on the current thread, or {@code null} outside a Run. */
    UUID currentRunId() {
        return CURRENT_RUN.isBound() ? CURRENT_RUN.get() : null;
    }

    /**
     * Requests interruption of a single active Run without affecting unrelated Runs.
     *
     * @return {@code true} if the Run was active and interruption was signaled
     */
    boolean stop(UUID id) {
        Run run = runs.get(id);
        return run != null && run.stop();
    }

    /**
     * Interrupts all active Runs and waits up to {@link #DEFAULT_SHUTDOWN_TIMEOUT} for their
     * threads to exit so cooperative looping Routines shut down cleanly without hanging Core.
     */
    void awaitCompletion() {
        stopAll(DEFAULT_SHUTDOWN_TIMEOUT);
    }

    /**
     * Interrupts all active Runs (including any started just before shutdown) and waits up to
     * {@code timeout} for their threads to exit. Logs a warning and returns if any non-cooperative
     * Run thread remains alive past the deadline.
     */
    void stopAll(Duration timeout) {
        synchronized (admissionLock) {
            accepting = false;
            acceptingExternal = false;
            pool.shutdown();
        }
        boolean interrupted = false;
        long deadlineNanos = System.nanoTime() + Math.max(0L, timeout.toNanos());

        while (true) {
            var running = runs.values().stream()
                .filter(run -> !run.isCompleted())
                .toList();

            if (running.isEmpty()) {
                break;
            }

            for (Run run : running) {
                run.stop();
            }

            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0L) {
                var remainingIds = running.stream().map(Run::getId).toList();
                logger.log(
                    Level.WARNING,
                    "Core shutdown timed out with active Runs still alive: " + remainingIds
                );
                break;
            }

            for (Run run : running) {
                remainingNanos = deadlineNanos - System.nanoTime();
                if (remainingNanos <= 0L) {
                    break;
                }
                long waitMillis = Math.max(1L, Math.min(remainingNanos / 1_000_000L, 100L));
                try {
                    run.awaitCompletion(waitMillis);
                } catch (InterruptedException exception) {
                    interrupted = true;
                }
            }
        }

        pool.shutdownNow();

        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Allows already executing Operations to compose ordinary Runs while external admission closes. */
    void closeExternalAdmission() {
        synchronized (admissionLock) {
            acceptingExternal = false;
        }
    }

    /** Gives configured Core shutdown occurrences the ordinary opportunity to finish their work. */
    void awaitRuns(List<UUID> ids, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        for (UUID id : ids) {
            Run run = getRun(id);
            if (run == null || run.isCompleted()) {
                continue;
            }
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                return;
            }
            try {
                run.awaitCompletion(Math.max(1L, remaining / 1_000_000L));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void requireAdmission() {
        if (!accepting || (!acceptingExternal && !CURRENT_RUN.isBound())) {
            throw new RejectedExecutionException("Core is stopping");
        }
    }

    private Run start(Run run, boolean closeOnFinish) {
        UUID id = run.getId();
        try {
            synchronized (admissionLock) {
                requireAdmission();
                runs.put(id, run);
                updateSummary(run);
                pool.execute(() -> ScopedValue.where(CURRENT_RUN, id).run(() -> {
                    run.attachThread(Thread.currentThread());
                    CompletableFuture<Void> finishFuture = null;
                    try {
                        finishFuture = run.execute(() -> updateSummary(run));
                    } finally {
                        try {
                            updateSummary(run);
                            // Clear any execution interrupt before closing resources so AutoCloseable
                            // cleanup is not aborted by a prior stop() signal.
                            Thread.interrupted();
                            closeOperation(run, closeOnFinish);
                            if (finishFuture != null) {
                                finishFuture.whenComplete((ignored, error) -> {
                                    if (error == null) {
                                        runs.remove(id, run);
                                    }
                                });
                            }
                        } finally {
                            run.detachThreadAndComplete();
                        }
                    }
                }));
            }
        } catch (RuntimeException | Error failure) {
            runs.remove(id, run);
            removeSummary(id);
            closeOperation(run, closeOnFinish);
            throw failure;
        }
        return run;
    }

    private void closeOperation(Run run, boolean closeOnFinish) {
        if (closeOnFinish && run.getOperation() instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception | LinkageError failure) {
                logger.log(Level.WARNING, "Cannot close Operation resources", failure);
            }
        }
    }

    private void updateSummary(Run run) {
        RunSummary summary = toSummary(run);
        synchronized (summaryLock) {
            Long previous = summaryRevisions.put(summary.id(), ++revision);
            if (previous != null) {
                sessionSummaries.remove(previous);
            }
            sessionSummaries.put(revision, summary);
            if (summary.finishedAt() == null) {
                activeSummaries.put(summary.id(), summary);
            } else {
                activeSummaries.remove(summary.id());
            }
        }
    }

    private void removeSummary(UUID id) {
        synchronized (summaryLock) {
            Long previous = summaryRevisions.remove(id);
            if (previous != null) {
                sessionSummaries.remove(previous);
            }
            activeSummaries.remove(id);
        }
    }

    /** Invokes the required public {@code Operation(Core)} constructor for class-based runs and recovery. */
    @SuppressWarnings("unchecked")
    private <T extends Operation<?, ?>> T constructOperation(Class<T> type) {
        try {
            Constructor<?> constructor = constructors.computeIfAbsent(type, clazz -> {
                try {
                    return clazz.getConstructor(Core.class);
                } catch (NoSuchMethodException missing) {
                    throw new IllegalArgumentException(
                        "Cannot construct " + clazz.getName(), missing
                    );
                }
            });
            return (T) constructor.newInstance(core);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalArgumentException(
                "Cannot construct " + type.getName(), failure
            );
        }
    }

    /**
     * Reconstructs and restarts an interrupted {@link ResumableRoutine} under its original UUID
     * and caller identity. Only invoked at Core startup for rows that have a recorded checkpoint.
     */
    void resume(RunDTO saved) {
        var info = core.getOperations().get(saved.operationClass());
        if (info == null) {
            throw new IllegalArgumentException(
                "Unknown Operation: " + saved.operationClass()
            );
        }

        if (!ResumableRoutine.class.isAssignableFrom(info.type())) {
            throw new IllegalStateException(
                "Routine does not support continuation: " + saved.operationClass()
            );
        }

        var database = core.getDatabase();
        var checkpoint = database.restoreCheckpoint(saved.checkpoint());
        Object input = database.restoreValue(saved.input(), info.inputType());
        List<Object> outputs = saved.intermediateOutputs().stream()
            .map(value -> (Object) database.restoreValue(value, info.outputType()))
            .toList();
        var operation = constructOperation(info.type());
        Run run;
        try {
            run = new Run(
                saved.id(), saved.callerId(), operation, input,
                saved.startedAt(), outputs, checkpoint
            );
        } catch (RuntimeException | Error failure) {
            if (operation instanceof AutoCloseable closeable) {
                try {
                    closeable.close();
                } catch (Exception | LinkageError closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
            throw failure;
        }
        // start() closes AutoCloseable operations on failure when closeOnFinish is true.
        start(run, true);
    }

    /** Returns active (or not-yet-persisted) Runs retained in memory for the current session. */
    List<Run> getRuns() {
        return List.copyOf(runs.values());
    }

    /** Returns lightweight summaries for all Runs started in the current session without hitting SQLite. */
    List<RunSummary> getSessionSummaries() {
        synchronized (summaryLock) {
            return List.copyOf(sessionSummaries.values());
        }
    }

    List<RunSummary> getActiveSummaries() {
        synchronized (summaryLock) {
            return List.copyOf(activeSummaries.values());
        }
    }

    RunSummaryUpdate getSessionSummaryUpdates(long afterRevision) {
        synchronized (summaryLock) {
            if (afterRevision < 0 || afterRevision > revision) {
                throw new IllegalArgumentException("Invalid session Run revision: " + afterRevision);
            }
            return new RunSummaryUpdate(revision,
                List.copyOf(sessionSummaries.tailMap(afterRevision, false).values()));
        }
    }

    List<RunSummary> getRecentSessionSummaries(int limit) {
        synchronized (summaryLock) {
            return sessionSummaries.descendingMap().values().stream().limit(limit).toList();
        }
    }

    /** Returns the active (or not-yet-persisted) in-memory Run for {@code id}, or {@code null} once persisted or from an earlier session. */
    Run getRun(UUID id) {
        return runs.get(id);
    }

    private static RunSummary toSummary(Run run) {
        var finishedAt = run.getFinishedAt();
        return new RunSummary(
            run.getId(),
            run.getCallerId(),
            run.getOperation().getClass().getName(),
            run.getStartedAt(),
            finishedAt,
            finishedAt != null && run.getException() != null
        );
    }
}
