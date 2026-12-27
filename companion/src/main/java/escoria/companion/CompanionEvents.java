package escoria.companion;

import java.util.List;
import java.util.Objects;

/**
 * Named Core events declared and emitted by the Companion, together with their plain Java
 * payload records.
 *
 * <p>These declarations make Companion lifecycle, interaction, window-association and prompt
 * events discoverable for owner-configured triggers without hardcoding any Operation bindings.
 */
public final class CompanionEvents {

    public static final String STARTUP = "companion.startup";
    public static final String STOP = "companion.stop";
    public static final String CLICK = "companion.click";
    public static final String DOUBLE_CLICK = "companion.double_click";
    public static final String PRESS_AND_HOLD = "companion.press_and_hold";
    public static final String WINDOW_ASSOCIATED = "companion.window_associated";
    public static final String PROMPT = "companion.prompt";

    private static final List<EventSpec> ALL = List.of(
        new EventSpec(STARTUP, "Emitted when the Companion starts and connects to Core."),
        new EventSpec(STOP, "Emitted when the Companion closes; Core and unrelated Runs keep running."),
        new EventSpec(CLICK, "Primary single click on the Companion."),
        new EventSpec(DOUBLE_CLICK, "Primary double click on the Companion."),
        new EventSpec(PRESS_AND_HOLD, "Primary press-and-hold gesture on the Companion."),
        new EventSpec(
            WINDOW_ASSOCIATED,
            "Emitted when the Companion is associated with or detached from a desktop window."
        ),
        new EventSpec(
            PROMPT,
            "Free-text prompt submitted in the Companion search/prompt box when no known action matched."
        )
    );

    private CompanionEvents() {}

    /**
     * Declaration metadata for one Companion event registered with Core.
     *
     * @param name        unique event name
     * @param description human-readable explanation of when the event is emitted
     */
    public record EventSpec(String name, String description) {
        public EventSpec {
            Objects.requireNonNull(name, "name");
            if (name.isBlank()) {
                throw new IllegalArgumentException("Event name must not be blank");
            }
            description = Objects.requireNonNullElse(description, "");
        }
    }

    /**
     * Payload emitted with Companion lifecycle, interaction and window-association events.
     * Window fields are {@code null} when no desktop window is currently associated.
     */
    public record InteractionPayload(
        String interaction,
        Long windowHandle,
        Long processId,
        String windowTitle,
        String processName
    ) {
        /** Builds an interaction payload capturing the optional associated window snapshot. */
        public static InteractionPayload of(String interaction, WindowAssociation association) {
            if (association == null) {
                return new InteractionPayload(interaction, null, null, null, null);
            }
            return new InteractionPayload(
                interaction,
                association.windowHandle(),
                association.processId(),
                association.windowTitle(),
                association.processName()
            );
        }
    }

    /**
     * Payload emitted with {@link #PROMPT} when the owner submits unresolved free text in the
     * search/prompt box. Window fields are {@code null} when no window is associated.
     */
    public record PromptPayload(
        String text,
        Long windowHandle,
        Long processId,
        String windowTitle,
        String processName
    ) {
        /** Builds a prompt payload capturing the optional associated window snapshot. */
        public static PromptPayload of(String text, WindowAssociation association) {
            if (association == null) {
                return new PromptPayload(text, null, null, null, null);
            }
            return new PromptPayload(
                text,
                association.windowHandle(),
                association.processId(),
                association.windowTitle(),
                association.processName()
            );
        }
    }

    /** Returns an immutable list of all Companion event specifications in declaration order. */
    public static List<EventSpec> all() {
        return ALL;
    }
}
