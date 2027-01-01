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
    public static final String SEARCH_ACTION = "companion.search_action";

    private static final String WINDOW_FIELDS =
        " Window fields (Long windowHandle, Long processId, String windowTitle, String processName) "
            + "are null when no window is associated.";
    private static final String STATIC_INPUT =
        " Void input or a configured scalar can also be used: a configured scalar is passed unchanged.";

    private static final List<EventSpec> ALL = List.of(
        interaction(STARTUP, "Emitted when the Companion starts and connects to Core."),
        interaction(STOP, "Emitted when the Companion closes; Core and unrelated Runs keep running."),
        interaction(CLICK, "Primary single click on the Companion."),
        interaction(DOUBLE_CLICK, "Primary double click on the Companion."),
        interaction(PRESS_AND_HOLD, "Primary press-and-hold gesture on the Companion."),
        interaction(WINDOW_ASSOCIATED,
            "Emitted when the Companion is associated with or detached from a desktop window."),
        new EventSpec(PROMPT,
            "Unresolved free text submitted through the Companion search box. Receive the owner's text "
                + "through a record field String text." + WINDOW_FIELDS + STATIC_INPUT),
        new EventSpec(SEARCH_ACTION,
            "An owner-configured action shown by its Trigger name in Companion search. The selected binding "
                + "is activated individually with configured input and optional associated-window context.")
    );

    private static EventSpec interaction(String name, String description) {
        return new EventSpec(name, description + " Event data can populate a record field String interaction."
            + WINDOW_FIELDS + STATIC_INPUT);
    }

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
     * search/prompt box. The text is a named field of the payload, accompanied by optional
     * window context; an Operation can receive it through a record input with the relevant fields.
     * Window fields are {@code null} when no window is associated.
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
