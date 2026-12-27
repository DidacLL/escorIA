package escoria.core;

import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Trigger fired periodically on a fixed interval.
 *
 * <p>All enabled {@code ScheduleTrigger} instances share a single lazily started daemon scheduler
 * that shuts down automatically when the last instance closes.
 */
public final class ScheduleTrigger extends Trigger {

    private static final Logger logger = Logger.getLogger(ScheduleTrigger.class.getName());
    private static final Object POOL_LOCK = new Object();
    private static ScheduledExecutorService scheduler;
    private static int activeCount;

    /**
     * Configuration record for periodic scheduling.
     *
     * @param intervalSeconds positive interval in seconds between invocations
     * @param runImmediately whether to fire once immediately upon activation
     */
    public record Config(long intervalSeconds, boolean runImmediately) {}

    private final Config config;
    private AutoCloseable registration;

    public ScheduleTrigger(
        Core core,
        UUID id,
        String name,
        Config config,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled
    ) {
        super(core, id, name, operationClass, input, enabled);
        if (config == null || config.intervalSeconds() <= 0) {
            throw new IllegalArgumentException("ScheduleTrigger requires a positive intervalSeconds.");
        }
        this.config = config;
    }

    @Override
    public Config getConfig() {
        return config;
    }

    @Override
    protected void start() {
        long initialDelay = config.runImmediately() ? 0L : config.intervalSeconds();
        registration = register(initialDelay, config.intervalSeconds(), () -> fire(null));
    }

    @Override
    public void close() throws Exception {
        AutoCloseable current = registration;
        registration = null;
        if (current != null) {
            current.close();
        }
    }

    private static AutoCloseable register(long initialDelaySeconds, long intervalSeconds, Runnable action) {
        synchronized (POOL_LOCK) {
            if (scheduler == null) {
                scheduler = Executors.newSingleThreadScheduledExecutor(runnable ->
                    Thread.ofPlatform().name("trigger-scheduler").daemon(true).unstarted(runnable)
                );
            }
            activeCount++;
            ScheduledFuture<?> future = scheduler.scheduleAtFixedRate(() -> {
                try {
                    action.run();
                } catch (RuntimeException failure) {
                    logger.log(Level.WARNING, "Scheduled trigger execution failed", failure);
                }
            }, initialDelaySeconds, intervalSeconds, TimeUnit.SECONDS);

            return () -> {
                future.cancel(false);
                synchronized (POOL_LOCK) {
                    activeCount = Math.max(0, activeCount - 1);
                    if (activeCount == 0 && scheduler != null) {
                        scheduler.shutdownNow();
                        scheduler = null;
                    }
                }
            };
        }
    }
}
