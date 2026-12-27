package escoria.core;

import java.util.Objects;

/**
 * Trigger fired periodically on a fixed interval.
 * Shares Core's instance-scoped lazy scheduler in {@link TriggerRegistry}.
 */
@Describe(
    title = "Schedule Trigger",
    value = "Fires periodically at a fixed interval in seconds."
)
public final class ScheduleTrigger extends Trigger<ScheduleTrigger.Config> {

    @Describe("Interval in seconds and whether to run once immediately upon activation.")
    public record Config(
        @Describe("Positive interval in seconds between executions.") long intervalSeconds,
        @Describe("If true, fires immediately on activation as well as periodically.") boolean runImmediately
    ) {
        public Config {
            if (intervalSeconds <= 0) {
                throw new IllegalArgumentException("ScheduleTrigger requires a positive intervalSeconds.");
            }
        }
    }

    private volatile AutoCloseable registration;

    public ScheduleTrigger(Core core, Binding binding, Config config) {
        super(core, binding, Objects.requireNonNull(config, "ScheduleTrigger requires a Config."));
    }

    @Override
    protected void start(TriggerRegistry registry) throws Exception {
        close();
        long initialDelay = getConfig().runImmediately() ? 0L : getConfig().intervalSeconds();
        registration = registry.registerSchedule(initialDelay, getConfig().intervalSeconds(), () -> fire(null));
    }

    @Override
    public void close() throws Exception {
        AutoCloseable current = registration;
        registration = null;
        if (current != null) {
            current.close();
        }
    }
}
