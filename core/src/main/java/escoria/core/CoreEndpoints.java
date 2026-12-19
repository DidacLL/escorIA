package escoria.core;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import escoria.protocol.FamilyDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.Request;
import escoria.protocol.Response;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.RunRequest;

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

                case "getActiveRuns" -> getActiveRuns();

                case "getRuns" -> core.getDatabase().getRuns();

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

    /** Reads recorded Run state from SQLite; transparency uses persisted records and logs, no live-DTO layer. */
    private RunDTO getRun(UUID id) {
        return core.getDatabase().getRun(id);
    }

    /** Returns recorded snapshots for Runs currently tracked as active in {@link RunExecutor}. */
    private List<RunDTO> getActiveRuns() {
        return core.getRunExecutor().getActiveRuns().stream()
            .map(Run::getId)
            .map(core.getDatabase()::getRun)
            .filter(Objects::nonNull)
            .toList();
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

        return core.getRunExecutor().runRaw(info.type(), input).getId();
    }
}
