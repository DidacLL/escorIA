package escoria.core;

import escoria.protocol.InputHint;

import java.util.UUID;

/**
 * {@link Trigger} that fires its bound {@link Operation} whenever a matching named event is
 * emitted via {@link Core#emitEvent(String, Object)} or {@code CoreClient.emitEvent}.
 */
@Describe(
    title = "Event Trigger",
    value = "Reacts to a named event emitted through Core or CoreClient and fires the bound Operation."
)
public class EventTrigger extends Trigger {

    /**
     * Configuration for an {@link EventTrigger}.
     *
     * @param eventName exact name of the event that activates this Trigger
     */
    @Describe(
        title = "Event Configuration",
        value = "Named event to listen for."
    )
    public record Config(
        @Describe(value = "Name of the event that fires this Trigger.", inputHint = InputHint.EVENT)
        String eventName
    ) {}

    private final String eventName;

    /**
     * Constructs an {@code EventTrigger}.
     *
     * @param core           resident Core instance
     * @param id             unique Trigger identifier
     * @param name           owner-facing Trigger name
     * @param operationClass concrete {@link Operation} class to execute when the event fires
     * @param input          optional configured Operation input (may be {@code null})
     * @param enabled        initial activation flag
     * @param config         event binding configuration
     */
    public EventTrigger(
        Core core,
        UUID id,
        String name,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled,
        Config config
    ) {
        super(core, id, name, operationClass, input, enabled, config);
        if (config == null || config.eventName() == null || config.eventName().isBlank()) {
            throw new IllegalArgumentException("EventTrigger requires a non-blank eventName");
        }
        this.eventName = config.eventName().strip();
    }

    /** Returns the named event listened to by this Trigger. */
    public String getEventName() {
        return eventName;
    }

    @Override
    protected void onEnable() {
        core.getTriggerRegistry().registerEventTrigger(eventName, this);
    }

    @Override
    protected void onDisable() {
        core.getTriggerRegistry().unregisterEventTrigger(eventName, this);
    }
}
