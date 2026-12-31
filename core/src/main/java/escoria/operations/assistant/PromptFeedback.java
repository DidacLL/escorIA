package escoria.operations.assistant;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.protocol.InputHint;
import escoria.routines.assistant.PromptAssistRoutine;

import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

import static escoria.operations.assistant.PromptPreferences.ROUTE_CAPTURE;
import static escoria.operations.assistant.PromptPreferences.ROUTE_RECALL;
import static escoria.operations.assistant.PromptPreferences.ROUTE_RESPOND;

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

    @Describe("Cue preference to teach and optional previous Run to annotate with feedback.")
    public record Input(
        @Describe("Optional UUID of a previous Prompt Assistant Run to correct or annotate.")
        UUID runId,
        @Describe(value = "Owner-selected cue. When omitted, a structured correction uses the previous interaction text.", inputHint = InputHint.SHORT_TEXT)
        String cue,
        @Describe(value = "Optional preferred route: RECALL, CAPTURE, or RESPOND.", inputHint = InputHint.SHORT_TEXT)
        String preferredRoute,
        @Describe(value = "Optional knowledge area for RECALL or CAPTURE.", inputHint = InputHint.SHORT_TEXT)
        String preferredArea,
        @Describe("Optional direct response text when preferredRoute is RESPOND.")
        String responseTemplate,
        @Describe("Optional feedback note retained in this feedback Run, together with the referenced Run ID.")
        String note
    ) {}

    @Describe("Saved preference details and whether interaction feedback was updated.")
    public record Result(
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
        var prior = input.runId() == null ? null : previous(input.runId());
        if ((cue == null || cue.isBlank()) && prior != null
                && (present(route) || present(area) || present(response))) {
            cue = prior.text();
            if (!present(route) && !present(response)) route = prior.route();
            if (!present(area)) area = prior.area();
        }
        boolean recordedFeedback = input.runId() != null && present(input.note());
        if (!present(cue) && !recordedFeedback) {
            throw new IllegalArgumentException("Provide a cue to teach or a valid Run ID to annotate.");
        }
        if (!present(cue)) return new Result("", "", "", recordedFeedback);
        route = resolveRoute(route, response);
        var saved = PromptPreferences.save(core.getRoot(), cue, route, area, response);
        return new Result(saved.cue(), saved.route(), saved.area(), recordedFeedback);
    }

    private record Previous(String text, String route, String area) {}

    private Previous previous(UUID id) {
        var live = core.getRun(id);
        PromptAssistRoutine.Input input;
        PromptAssistRoutine.Result result;
        if (live != null) {
            if (!(live.getOperation() instanceof PromptAssistRoutine) || live.getFinishedAt() == null
                    || live.getException() != null) {
                throw new IllegalArgumentException("Expected a completed Prompt Assistant Run: " + id);
            }
            input = (PromptAssistRoutine.Input) live.getInput();
            result = live.getOutput();
        } else {
            var database = core.getDatabase();
            var recorded = database.getRun(id);
            if (recorded == null || !PromptAssistRoutine.class.getName().equals(recorded.operationClass())
                    || recorded.finishedAt() == null || recorded.exception() != null) {
                throw new IllegalArgumentException("Expected a completed Prompt Assistant Run: " + id);
            }
            input = database.getInput(id, PromptAssistRoutine.Input.class);
            result = database.getOutput(id, PromptAssistRoutine.Result.class);
        }
        if (input == null || result == null) {
            throw new IllegalArgumentException("Prompt Assistant Run has no recorded result: " + id);
        }
        return new Previous(input.text().strip(), result.route(), result.area());
    }

    private static String resolveRoute(String rawRoute, String response) {
        String route = present(rawRoute) ? rawRoute.strip().toUpperCase(Locale.ROOT)
            : present(response) ? ROUTE_RESPOND : ROUTE_RECALL;
        return switch (route) {
            case ROUTE_RESPOND -> {
                if (!present(response)) {
                    throw new IllegalArgumentException("RESPOND preference requires a non-blank responseTemplate.");
                }
                yield route;
            }
            case ROUTE_RECALL, ROUTE_CAPTURE -> route;
            default -> throw new IllegalArgumentException(
                "Unsupported preferredRoute '" + rawRoute + "'. Use RECALL, CAPTURE, or RESPOND.");
        };
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
