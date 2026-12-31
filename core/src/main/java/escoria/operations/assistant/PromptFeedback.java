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
    value = "Teaches an explicit cue preference or corrects the preference for a previous interaction."
)
public class PromptFeedback
        extends Operation<PromptFeedback.Input, PromptFeedback.Result> {

    @Describe("Cue preference to teach and optional interaction ID to annotate with feedback.")
    public record Input(
        @Describe("Optional past interaction ID to correct or annotate.")
        Long interactionId,
        @Describe(value = "Owner-selected cue. When omitted, a structured correction uses the previous interaction text.", inputHint = InputHint.SHORT_TEXT)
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
        String cue = input.cue();
        String route = input.preferredRoute();
        String area = input.preferredArea();
        String response = input.responseTemplate();
        var prior = input.interactionId() == null ? null
            : AssistantExperienceStore.findInteraction(core.getRoot(), input.interactionId())
                .orElseThrow(() -> new IllegalArgumentException("Unknown interaction ID."));
        if ((cue == null || cue.isBlank()) && prior != null
                && (present(route) || present(area) || present(response))) {
            cue = prior.text();
            if (!present(route) && !present(response)) route = prior.route();
            if (!present(area)) area = prior.area();
        }
        AssistantExperienceStore.Preference saved = null;
        if (present(cue)) {
            saved = AssistantExperienceStore.upsertPreference(core.getRoot(), cue, route, area, response);
        }
        boolean recordedFeedback = false;
        if (input.interactionId() != null && present(input.note())) {
            recordedFeedback = AssistantExperienceStore.attachFeedback(core.getRoot(), input.interactionId(), input.note());
        }
        if (saved == null) {
            if (!recordedFeedback) {
                throw new IllegalArgumentException("Provide a cue to teach or a valid interactionId to annotate.");
            }
            return new Result(0L, "", "", "", true);
        }

        return new Result(saved.id(), saved.cue(), saved.route(), saved.area(), recordedFeedback);
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
