package escoria.core;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import escoria.protocol.FamilyDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.Request;
import escoria.protocol.Response;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.RunRequest;
import escoria.protocol.RunSummary;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Process-boundary request dispatcher for {@link CoreServer}.
 *
 * <p>Adapts incoming JSON {@link Request}s to {@link Core}, {@link RunExecutor}, {@link Database}
 * and {@link RoutineCompiler}, keeping transport and JSON concerns out of {@code Core}. All JSON
 * conversion here runs on socket worker threads, never on Operation execution threads.
 */
public class CoreEndpoints {

    private final Core core;

    private final ObjectMapper mapper =
        JsonMapper.builder().build();

    public CoreEndpoints(Core core) {
        this.core = core;
    }

    /** Dispatches one protocol request by method name and wraps either the result or error string. */
    public Response handle(Request request) {
        try {
            Object result = switch (request.method()) {
                case "run" -> run(
                    mapper.treeToValue(
                        request.arguments(),
                        RunRequest.class
                    )
                );

                case "getRun" -> getRun(
                    mapper.treeToValue(request.arguments(), UUID.class)
                );

                case "getSessionRunSummaries" -> getSessionRunSummaries();

                case "getRunSummaries" -> getRunSummaries();

                case "getOperations" -> getOperations();

                case "getFamilies" -> getFamilies();

                case "getRoutines" -> core.getDatabase().getRoutines();

                case "saveRoutine" -> {
                    var source = mapper.treeToValue(
                        request.arguments(), RoutineSource.class
                    );
                    // Wait for the async writer so subsequent reads see the saved source.
                    core.getDatabase().saveRoutine(source).join();
                    yield null;
                }

                case "compileRoutine" -> {
                    var source = mapper.treeToValue(
                        request.arguments(), RoutineSource.class
                    );
                    // Always save before compiling so failed edits stay preserved in SQLite.
                    core.getDatabase().saveRoutine(source).join();
                    yield core.getRoutineCompiler().compile(source);
                }

                // TODO: Add owner-question / answer endpoints when asynchronous owner interaction is implemented.

                default -> throw new IllegalArgumentException(
                    "Unknown method: " + request.method()
                );
            };

            return new Response(
                mapper.valueToTree(result),
                null
            );

        } catch (Exception exception) {
            return new Response(null, exception.toString());
        }
    }

    private List<OperationDTO> getOperations() {
        var families = core.getFamilies().values();

        return core.getOperations().values().stream()
            .map(info -> new OperationDTO(
                info.type().getName(),
                info.inputType().getCanonicalName(),
                info.outputType().getCanonicalName(),
                families.stream()
                    .map(Core.FamilyInfo::type)
                    .filter(family -> family.isAssignableFrom(info.type()))
                    .map(Class::getName)
                    .sorted()
                    .toList()
            ))
            .sorted(Comparator.comparing(OperationDTO::className))
            .toList();
    }

    private List<FamilyDTO> getFamilies() {
        return core.getFamilies().values().stream()
            .map(info -> new FamilyDTO(
                info.type().getName(),
                info.inputType().getCanonicalName(),
                info.outputType().getCanonicalName()
            ))
            .sorted(Comparator.comparing(FamilyDTO::className))
            .toList();
    }

    /** Returns the session Run from memory when present, falling back to SQLite for earlier sessions. */
    private RunDTO getRun(UUID id) {
        var run = core.getRunExecutor().getRun(id);
        return run != null
            ? toDTO(run)
            : core.getDatabase().getRun(id);
    }

    /** Returns lightweight summaries for all Runs retained in memory for the current session, newest first. */
    private List<RunSummary> getSessionRunSummaries() {
        return core.getRunExecutor().getRuns().stream()
            .map(this::toSummary)
            .sorted(Comparator.comparing(
                RunSummary::startedAt,
                Comparator.nullsFirst(Comparator.reverseOrder())
            ))
            .toList();
    }

    /** Merges historical SQLite Run summaries with fresher in-memory session Runs, newest first. */
    private List<RunSummary> getRunSummaries() {
        var byId = new LinkedHashMap<UUID, RunSummary>();

        for (var recorded : core.getDatabase().getRunSummaries()) {
            byId.put(recorded.id(), recorded);
        }
        for (var sessionRun : core.getRunExecutor().getRuns()) {
            byId.put(sessionRun.getId(), toSummary(sessionRun));
        }

        return byId.values().stream()
            .sorted(Comparator.comparing(
                RunSummary::startedAt,
                Comparator.nullsFirst(Comparator.reverseOrder())
            ))
            .toList();
    }

    private RunSummary toSummary(Run run) {
        return new RunSummary(
            run.getId(),
            run.getCallerId(),
            run.getOperation().getClass().getName(),
            run.getStartedAt(),
            run.getFinishedAt(),
            run.getException() != null
        );
    }

    /** Converts an in-memory Run to its wire DTO on the socket thread (never on the Run thread). */
    private RunDTO toDTO(Run run) {
        var failure = run.getException();
        var checkpoint = run.getCheckpoint();

        return new RunDTO(
            run.getId(),
            run.getCallerId(),
            run.getOperation().getClass().getName(),
            mapper.valueToTree(run.getInput()),
            run.getIntermediateOutputs().stream()
                .map(value -> mapper.<JsonNode>valueToTree(value))
                .toList(),
            failure == null ? mapper.valueToTree(run.getOutput()) : null,
            run.getStartedAt(),
            run.getFinishedAt(),
            failure == null ? null : failure.toString(),
            checkpoint == null ? null : mapper.valueToTree(checkpoint)
        );
    }

    /** Decodes JSON input into the discovered concrete {@code inputType} and starts the Operation. */
    private UUID run(RunRequest request) {
        var info = core.getOperations().get(request.operationClass());
        if (info == null) {
            throw new IllegalArgumentException(
                "Unknown Operation: " + request.operationClass()
            );
        }

        Object input = request.input() == null || request.input().isNull()
            ? null
            : mapper.treeToValue(request.input(), info.inputType());

        return core.getRunExecutor().runRaw(
            info.type(),
            input,
            request.callerId()
        ).getId();
    }
}
