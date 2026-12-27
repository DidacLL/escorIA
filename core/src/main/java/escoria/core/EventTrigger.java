package escoria.core;

import java.util.Objects;

/**
 * Trigger fired when a named event is emitted to Core via {@link Core#emit(String, Object)} or
 * {@code CoreClient.emit(...)}.
 */
@Describe(
    title = "Event Trigger",
    value = "Fires whenever a declared named event (Core lifecycle, Companion gesture, Dashboard shortcut, etc.) is emitted."
)
public final class EventTrigger extends Trigger<EventTrigger.Config> {

    @Describe("Named event to listen for.")
    public record Config(@Describe("Declared event name (e.g. core.startup, companion.click).") String eventName) {
        public Config {
            if (eventName == null || eventName.isBlank()) {
                throw new IllegalArgumentException("EventTrigger requires a non-blank eventName.");
            }
            eventName = eventName.strip();
        }
    }

    private volatile AutoCloseable registration;

    public EventTrigger(Core core, Binding binding, Config config) {
        super(core, binding, Objects.requireNonNull(config, "EventTrigger requires a Config."));
    }

    @Override
    protected void start(TriggerRegistry registry) throws Exception {
        close();
        String eventName = getConfig().eventName();
        boolean isRunFinished = TriggerRegistry.EVENT_RUN_FINISHED.equals(eventName);
        registration = registry.addEventListener(eventName, payload -> {
            if (isRunFinished) {
                // Propagate finish-event suppression through this Run and all nested child Runs so
                // neither Routines nor pairs of core.run.finished triggers can fork-bomb.
                ScopedValue.where(RunExecutor.SUPPRESS_FINISH_EVENT, true).run(() -> fire(payload));
            } else {
                fire(payload);
            }
        });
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
