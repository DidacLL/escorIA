package escoria.routines.assistant;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.protocol.InputHint;
import escoria.operations.assistant.AssistantExperienceStore;
import escoria.operations.assistant.PromptFeedback;
import escoria.routines.desktop.ContextNoteCaptureRoutine;
import escoria.operations.knowledge.KnowledgeStore;
import escoria.routines.knowledge.KnowledgeRecallRoutine;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/** Applies owner-taught cue preferences and retrieves knowledge from owner-selected areas. */
@Describe(
    title = "Prompt Assistant",
    category = "Everyday Assistance",
    value = "Applies owner-taught cue preferences, captures notes and recalls knowledge from configured areas."
)
public class PromptAssistRoutine
        extends Routine<PromptAssistRoutine.Input, PromptAssistRoutine.Result> {

    @Describe("Prompt text, owner-selected knowledge areas, desktop context and optional answer extraction.")
    public record Input(
        @Describe("Prompt or question entered by the owner.")
        String text,
        @Describe(value = "Optional target knowledge area override.", inputHint = InputHint.SHORT_TEXT)
        String area,
        @Describe("Optional ordered knowledge areas to try when no specific area is selected.")
        List<String> recallAreas,
        @Describe("Optional maximum number of matching notes.")
        Integer maxResults,
        @Describe("Optional native window handle from Companion or a desktop Trigger.")
        Long windowHandle,
        @Describe("Optional owning process ID from Companion or a desktop Trigger.")
        Long processId,
        @Describe(value = "Optional active window title.", inputHint = InputHint.SHORT_TEXT)
        String windowTitle,
        @Describe(value = "Optional active process/application name.", inputHint = InputHint.SHORT_TEXT)
        String processName,
        @Describe("Extract an answer from matching notes when a compatible QA model is available.")
        Boolean extractAnswer,
        @Describe("Publish a Core owner notification with the result (defaults to true when omitted).")
        Boolean notifyOwner
    ) {
        public Input(String text) {
            this(text, null, null, null, null, null, null, null, Boolean.FALSE, Boolean.FALSE);
        }
    }

    @Describe("Structured assistant decision, retrieved matches, and recorded interaction ID for feedback.")
    public record Result(
        long interactionId,
        String route,
        String area,
        String summary,
        List<KnowledgeRecallRoutine.Match> matches,
        boolean usedLearnedPreference,
        KnowledgeRecallRoutine.Answer answer
    ) {}

    public PromptAssistRoutine(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.text() == null || input.text().isBlank()) {
            throw new IllegalArgumentException("Prompt text must not be blank.");
        }
        String prompt = input.text().strip();
        String explicitArea = trimToNull(input.area());

        Optional<AssistantExperienceStore.Preference> learned =
            AssistantExperienceStore.findMatchingPreference(core.getRoot(), prompt);

        if (learned.isPresent()) {
            var pref = learned.get();
            String resolvedArea = explicitArea != null
                ? explicitArea
                : trimToNull(pref.area());

            if (AssistantExperienceStore.ROUTE_RESPOND.equals(pref.route())) {
                String summary = pref.responseTemplate();
                long interactionId = AssistantExperienceStore.recordInteraction(
                    core.getRoot(), prompt, AssistantExperienceStore.ROUTE_RESPOND,
                    resolvedArea == null ? "" : resolvedArea, summary);
                maybeNotify(input, summary);
                return new Result(
                    interactionId, AssistantExperienceStore.ROUTE_RESPOND,
                    resolvedArea == null ? "" : resolvedArea,
                    summary, List.of(), true, null
                );
            }

            if (AssistantExperienceStore.ROUTE_CAPTURE.equals(pref.route())) {
                String cleaned = stripCuePrefix(prompt, pref.cue());
                return runCapture(input, resolvedArea, cleaned, true);
            }

            String query = stripCuePrefix(prompt, pref.cue());
            return runRecall(input, resolvedArea, query.isBlank() ? prompt : query, true);
        }

        return runRecall(input, explicitArea, prompt, false);
    }

    private Result runCapture(Input input, String area, String noteText, boolean learned) {
        ContextNoteCaptureRoutine.Result captured = core.run(
            ContextNoteCaptureRoutine.class,
            new ContextNoteCaptureRoutine.Input(
                area,
                noteText,
                null,
                input.windowHandle(),
                input.processId(),
                input.windowTitle(),
                input.processName(),
                Boolean.FALSE
            )
        ).await();

        String summary = (captured.created() ? "Saved note '" : "Updated note '")
            + captured.title() + "' in " + captured.area() + ".";
        long interactionId = AssistantExperienceStore.recordInteraction(
            core.getRoot(), input.text().strip(), AssistantExperienceStore.ROUTE_CAPTURE,
            captured.area(), summary);
        maybeNotify(input, summary);
        return new Result(
            interactionId, AssistantExperienceStore.ROUTE_CAPTURE, captured.area(),
            summary, List.of(), learned, null
        );
    }

    private Result runRecall(Input input, String explicitArea, String query, boolean learned) {
        List<String> areas = explicitArea != null ? List.of(explicitArea)
            : input.recallAreas() == null ? List.of()
            : input.recallAreas().stream().map(PromptAssistRoutine::trimToNull)
                .filter(java.util.Objects::nonNull).distinct().toList();
        if (areas.isEmpty()) areas = List.of(KnowledgeStore.normalizeArea(null));

        KnowledgeRecallRoutine.Result recalled = null;
        for (String area : areas) {
            recalled = core.run(KnowledgeRecallRoutine.class,
                new KnowledgeRecallRoutine.Input(area, query, input.maxResults(), input.extractAnswer())).await();
            if (!recalled.matches().isEmpty()) break;
        }

        String summary;
        if (recalled.answer() != null) {
            summary = recalled.answer().text();
        } else if (recalled.matches().isEmpty()) {
            summary = "No matching notes found in " + String.join(", ", areas) + ".";
        } else {
            var top = recalled.matches().getFirst();
            summary = top.title() + ": " + top.excerpt();
        }

        long interactionId = AssistantExperienceStore.recordInteraction(
            core.getRoot(), input.text().strip(), AssistantExperienceStore.ROUTE_RECALL, recalled.area(), summary);
        maybeNotify(input, summary);
        return new Result(
            interactionId, AssistantExperienceStore.ROUTE_RECALL, recalled.area(),
            summary, recalled.matches(), learned, recalled.answer()
        );
    }

    private void maybeNotify(Input input, String message) {
        if (!Boolean.FALSE.equals(input.notifyOwner()) && message != null && !message.isBlank()) {
            core.notifyOwner(message);
        }
    }

    private static String stripCuePrefix(String prompt, String cue) {
        String cueKey = cue.toLowerCase(Locale.ROOT);
        if (prompt.toLowerCase(Locale.ROOT).equals(cueKey)) return "";
        for (int i = 1; i < prompt.length(); i++) {
            char separator = prompt.charAt(i);
            if ((separator == ':' || Character.isWhitespace(separator))
                    && prompt.substring(0, i).stripTrailing().toLowerCase(Locale.ROOT).equals(cueKey)) {
                return prompt.substring(i + 1).strip();
            }
        }
        return prompt;
    }

    private static String trimToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.strip();
    }
}
