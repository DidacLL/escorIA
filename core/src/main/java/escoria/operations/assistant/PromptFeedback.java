package escoria.operations.assistant;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.protocol.InputHint;
import escoria.routines.assistant.PromptAssistRoutine;

import java.util.function.Consumer;

/**
 * Preference-editing Operation that lets the owner teach {@link PromptAssistRoutine}
 * routing preferences, default knowledge areas, or direct responses for recurring cues, and
 * optionally record feedback on a previous assistant interaction.
 */
@Describe(
    title = "Teach Prompt Preference",
    category = "Everyday Assistance",
    value = "Teaches Prompt Assistant a cue preference (RECALL, CAPTURE, or RESPOND) and optionally attaches feedback to a previous interaction."
)
public class PromptFeedback
        extends Operation<PromptFeedback.Input, PromptFeedback.Result> {

    @Describe("Cue preference to teach and optional interaction ID to annotate with feedback.")
    public record Input(
        @Describe("Optional interaction ID returned by Prompt Assistant to record feedback against.")
        Long interactionId,
        @Describe(value = "Word or phrase cue that triggers this preference (for example 'standup' or 'thesis').", inputHint = InputHint.SHORT_TEXT)
        String cue,
        @Describe(value = "Optional preferred route: RECALL, CAPTURE, or RESPOND.", inputHint = InputHint.SHORT_TEXT)
        String preferredRoute,
        @Describe(value = "Optional knowledge area for RECALL or CAPTURE.", inputHint = InputHint.SHORT_TEXT)
        String preferredArea,
        @Describe("Optional direct response text when preferredRoute is RESPOND.")
        String responseTemplate,
        @Describe("Optional feedback note stored alongside the referenced interaction.")
        String note
    ) {}

    @Describe("Saved preference details and whether interaction feedback was updated.")
    public record Result(
        long preferenceId,
        String cue,
        String route,
        String area,
        boolean recordedFeedback
    ) {}

    public PromptFeedback(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null) {
            throw new IllegalArgumentException("Input is required.");
        }
        AssistantExperienceStore.Preference saved = null;
        if (input.cue() != null && !input.cue().isBlank()) {
            saved = AssistantExperienceStore.upsertPreference(core.getRoot(), input.cue(),
                input.preferredRoute(), input.preferredArea(), input.responseTemplate());
        }
        boolean recordedFeedback = false;
        if (input.interactionId() != null && input.interactionId() > 0) {
            recordedFeedback = AssistantExperienceStore.attachFeedback(core.getRoot(), input.interactionId(),
                input.note() != null && !input.note().isBlank() ? input.note() : input.preferredRoute());
        }
        if (saved == null) {
            if (!recordedFeedback) {
                throw new IllegalArgumentException("Provide a cue to teach or a valid interactionId to annotate.");
            }
            return new Result(0L, "", "", "", true);
        }

        return new Result(saved.id(), saved.cue(), saved.route(), saved.area(), recordedFeedback);
    }
}
