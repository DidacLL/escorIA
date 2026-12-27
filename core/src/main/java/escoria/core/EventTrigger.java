package escoria.core;

import java.util.UUID;

/**
 * Trigger fired when a named event is emitted to Core via {@link Core#emit(String, Object)} or
 * {@code CoreClient.emit(...)}. Covers Companion events, Dashboard actions, Core lifecycle events,
 * Routine-emitted events, and external callers without requiring frontends to know bound Operations.
 */
public final class EventTrigger extends Trigger {

    /** Configuration record identifying the event name this trigger listens to. */
    public record Config(String eventName) {}

    private final Config config;
    private AutoCloseable registration;

    public EventTrigger(
        Core core,
        UUID id,
        String name,
        Config config,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled
    ) {
        super(core, id, name, operationClass, input, enabled);
        if (config == null || config.eventName() == null || config.eventName().isBlank()) {
            throw new IllegalArgumentException("EventTrigger requires a non-blank eventName.");
        }
        this.config = new Config(config.eventName().strip());
    }

    @Override
    public Config getConfig() {
        return config;
    }

    @Override
    protected void start() {
        registration = core.getTriggerRegistry().addEventListener(config.eventName(), this::onEvent);
    }

    private void onEvent(Object payload) {
        // Prevent self-retriggering loops on core.run.finished without blocking Trigger A -> Trigger B.
        if (payload instanceof Run run && callerId().equals(run.getCallerId())) {
            return;
        }
        fire(payload);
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
