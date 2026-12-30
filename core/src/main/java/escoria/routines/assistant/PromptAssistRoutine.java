package escoria.routines.assistant;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.protocol.InputHint;
import escoria.operations.assistant.AssistantExperienceStore;
import escoria.operations.assistant.PromptFeedback;
import escoria.routines.desktop.ContextNoteCaptureRoutine;
import escoria.routines.document.DocumentInboxIntakeRoutine;
import escoria.routines.knowledge.KnowledgeRecallRoutine;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Layered everyday-assistance Routine designed to bind directly to {@code companion.prompt}
 * (via {@code EventTrigger}) or be invoked directly from Playground, CLI, or MCP.
 *
 * <p>Resolution order:
 * <ol>
 *   <li>Owner-taught preferences stored in {@link AssistantExperienceStore} (learned via
 *       {@link PromptFeedback}).</li>
 *   <li>Explicit capture cues ({@code remember:}, {@code note:}, {@code save:}, {@code recorda:},
 *       {@code nota:}) routed to {@link ContextNoteCaptureRoutine} with window provenance.</li>
 *   <li>Knowledge recall via {@link KnowledgeRecallRoutine} (FTS5, upgrading automatically to ONNX dense reranking and optional local synthesis when
 *       configured), falling back across {@code personal} and {@code documents} when no area is
 *       specified.</li>
 * </ol>
 */
@Describe(
    title = "Prompt Assistant",
    category = "Everyday Assistance",
    value = "Routes a prompt using learned owner preferences, note capture, or adaptive knowledge recall with optional local LLM synthesis."
)
public class PromptAssistRoutine
        extends Routine<PromptAssistRoutine.Input, PromptAssistRoutine.Result> {

    private static final List<String> CAPTURE_PREFIXES = List.of(
        "remember:", "note:", "save:", "recorda:", "nota:"
    );

    @Describe("Prompt text and optional area, Companion/window context, synthesis, and notification flags.")
    public record Input(
        @Describe("Prompt or question entered by the owner.")
        String text,
        @Describe(value = "Optional target knowledge area override.", inputHint = InputHint.SHORT_TEXT)
        String area,
        @Describe("Optional native window handle from Companion or a desktop Trigger.")
        Long windowHandle,
        @Describe("Optional owning process ID from Companion or a desktop Trigger.")
        Long processId,
        @Describe(value = "Optional active window title.", inputHint = InputHint.SHORT_TEXT)
        String windowTitle,
        @Describe(value = "Optional active process/application name.", inputHint = InputHint.SHORT_TEXT)
        String processName,
        @Describe("Optional toggle to synthesize a concise answer using local llama.cpp when configured.")
        Boolean synthesize,
        @Describe("Publish a Core owner notification with the result (defaults to true when omitted).")
        Boolean notifyOwner
    ) {
        public Input(String text) {
            this(text, null, null, null, null, null, Boolean.FALSE, Boolean.FALSE);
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
        boolean usedLocalLlm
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
                    summary, List.of(), true, false
                );
            }

            if (AssistantExperienceStore.ROUTE_CAPTURE.equals(pref.route())) {
                String cleaned = stripCuePrefix(prompt, pref.cue());
                return runCapture(input, resolvedArea, cleaned, true);
            }

            // ROUTE_RECALL with learned preferred area.
            return runRecall(input, resolvedArea, prompt, true);
        }

        String capturePayload = extractExplicitCapturePayload(prompt);
        if (capturePayload != null) {
            return runCapture(input, explicitArea, capturePayload, false);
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
            summary, List.of(), learned, false
        );
    }

    private Result runRecall(Input input, String explicitArea, String query, boolean learned) {
        String targetArea = explicitArea != null ? explicitArea : "personal";
        KnowledgeRecallRoutine.Result recalled = core.run(
            KnowledgeRecallRoutine.class,
            new KnowledgeRecallRoutine.Input(targetArea, query, 5, input.synthesize())
        ).await();

        // When no explicit area was requested and 'personal' has no matches, check indexed documents too.
        if (explicitArea == null && recalled.matches().isEmpty()) {
            KnowledgeRecallRoutine.Result docRecall = core.run(
                KnowledgeRecallRoutine.class,
                new KnowledgeRecallRoutine.Input(DocumentInboxIntakeRoutine.DEFAULT_AREA, query, 5, input.synthesize())
            ).await();
            if (!docRecall.matches().isEmpty()) {
                recalled = docRecall;
            }
        }

        String summary;
        if (recalled.synthesizedAnswer() != null && !recalled.synthesizedAnswer().isBlank()) {
            summary = recalled.synthesizedAnswer();
        } else if (recalled.matches().isEmpty()) {
            summary = explicitArea == null ? "No matching personal notes or documents found."
                : "No matching notes found in " + recalled.area() + ".";
        } else {
            var top = recalled.matches().getFirst();
            summary = top.title() + ": " + preview(top.content(), 180);
        }

        long interactionId = AssistantExperienceStore.recordInteraction(
            core.getRoot(), query, AssistantExperienceStore.ROUTE_RECALL, recalled.area(), summary);
        maybeNotify(input, summary);
        return new Result(
            interactionId, AssistantExperienceStore.ROUTE_RECALL, recalled.area(),
            summary, recalled.matches(), learned, recalled.usedLocalLlm()
        );
    }

    private void maybeNotify(Input input, String message) {
        if (!Boolean.FALSE.equals(input.notifyOwner()) && message != null && !message.isBlank()) {
            core.notifyOwner(message);
        }
    }

    private static String extractExplicitCapturePayload(String prompt) {
        String lower = prompt.toLowerCase(Locale.ROOT);
        for (String prefix : CAPTURE_PREFIXES) {
            if (lower.startsWith(prefix)) {
                String rest = prompt.substring(prefix.length()).strip();
                return rest;
            }
        }
        return null;
    }

    private static String stripCuePrefix(String prompt, String cue) {
        String lower = prompt.toLowerCase(Locale.ROOT);
        String cueLower = cue.toLowerCase(Locale.ROOT);
        if (lower.equals(cueLower)) return "";
        if (lower.startsWith(cueLower + ":")) {
            return prompt.substring(cue.length() + 1).strip();
        }
        if (lower.startsWith(cueLower + " ")) {
            return prompt.substring(cue.length() + 1).strip();
        }
        return prompt;
    }

    private static String preview(String content, int maxChars) {
        String oneLine = content.replaceAll("\\s+", " ").strip();
        if (oneLine.length() <= maxChars) {
            return oneLine;
        }
        return oneLine.substring(0, maxChars - 3).stripTrailing() + "...";
    }

    private static String trimToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.strip();
    }
}
