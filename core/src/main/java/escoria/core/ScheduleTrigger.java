package escoria.core;

import escoria.protocol.InputHint;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * {@link Trigger} that runs its bound {@link Operation} on a simple fixed interval or once daily
 * at a configured local {@code HH:MM} time.
 *
 * <p>Uses a single lazy daemon scheduler in {@link TriggerRegistry} that is only started when at
 * least one {@code ScheduleTrigger} is enabled and shut down when none remain active.
 */
@Describe(
    title = "Schedule Trigger",
    value = "Runs an Operation or Routine repeatedly every N seconds, or once per day at a local HH:MM time."
)
public class ScheduleTrigger extends Trigger {

    @Describe(
        title = "Schedule Configuration",
        value = "Provide either intervalSeconds (repeat delay) OR dailyTime (24-hour HH:MM)."
    )
    public record Config(
        @Describe("Repeat delay in seconds (e.g. 60 for every minute). Leave blank when using dailyTime.")
        Integer intervalSeconds,
        @Describe(value = "Optional daily local 24-hour time in HH:MM format (e.g. 09:00). Leave blank when using intervalSeconds.", inputHint = InputHint.TIME)
        String dailyTime
    ) {}

    private static final Logger logger = Logger.getLogger(ScheduleTrigger.class.getName());

    private final Integer intervalSeconds;
    private final LocalTime dailyTime;
    private ScheduledFuture<?> scheduled;
    private volatile long generation;

    public ScheduleTrigger(
        Core core,
        UUID id,
        String name,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled,
        Config config
    ) {
        super(core, id, name, operationClass, input, enabled, config);
        if (config == null) {
            throw new IllegalArgumentException("ScheduleTrigger requires either intervalSeconds or dailyTime");
        }
        Integer seconds = config.intervalSeconds();
        String rawDaily = config.dailyTime() == null ? "" : config.dailyTime().strip();
        boolean hasInterval = seconds != null;
        boolean hasDaily = !rawDaily.isEmpty();
        if (hasInterval == hasDaily) {
            throw new IllegalArgumentException(
                "ScheduleTrigger requires exactly one of intervalSeconds or dailyTime (not both or neither)"
            );
        }
        if (hasInterval) {
            if (seconds < 1) {
                throw new IllegalArgumentException("intervalSeconds must be at least 1");
            }
            this.intervalSeconds = seconds;
            this.dailyTime = null;
        } else {
            this.intervalSeconds = null;
            try {
                this.dailyTime = LocalTime.parse(rawDaily);
            } catch (DateTimeParseException invalid) {
                throw new IllegalArgumentException(
                    "dailyTime must use 24-hour HH:MM format (e.g. 09:00): '" + rawDaily + "'"
                );
            }
        }
    }

    public Integer getIntervalSeconds() {
        return intervalSeconds;
    }

    public LocalTime getDailyTime() {
        return dailyTime;
    }

    @Override
    protected synchronized void onEnable() {
        if (scheduled != null && !scheduled.isCancelled()) {
            return;
        }
        long current = ++generation;
        var scheduler = core.getTriggerRegistry().acquireScheduler();
        try {
            if (intervalSeconds != null) {
                long delay = intervalSeconds.longValue();
                scheduled = scheduler.scheduleWithFixedDelay(() -> tick(current), delay, delay, TimeUnit.SECONDS);
            } else {
                scheduleNextDaily(scheduler, current);
            }
        } catch (RuntimeException | Error failure) {
            core.getTriggerRegistry().releaseScheduler();
            throw failure;
        }
    }

    @Override
    protected synchronized void onDisable() {
        generation++;
        if (scheduled != null) {
            scheduled.cancel(false);
            scheduled = null;
            core.getTriggerRegistry().releaseScheduler();
        }
    }

    private void tick(long current) {
        if (!isEnabled() || generation != current) {
            return;
        }
        try {
            fire(null);
        } catch (RuntimeException failure) {
            logger.log(Level.WARNING, "Scheduled occurrence failed for Trigger " + getId(), failure);
        }
    }

    private void scheduleNextDaily(ScheduledExecutorService scheduler, long current) {
        long delayMillis = millisUntilNext(dailyTime, ZonedDateTime.now());
        scheduled = scheduler.schedule(() -> {
            tick(current);
            synchronized (ScheduleTrigger.this) {
                if (isEnabled() && generation == current && !scheduler.isShutdown()) {
                    scheduleNextDaily(scheduler, current);
                }
            }
        }, delayMillis, TimeUnit.MILLISECONDS);
    }

    static long millisUntilNext(LocalTime target, ZonedDateTime now) {
        ZonedDateTime next = now.toLocalDate().atTime(target).atZone(now.getZone());
        if (!next.isAfter(now)) {
            next = now.toLocalDate().plusDays(1).atTime(target).atZone(now.getZone());
        }
        return Math.max(1000L, Duration.between(now, next).toMillis());
    }
}
