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

public class CoreEndpoints {

    private final Core core;

    private final ObjectMapper mapper =
        JsonMapper.builder().build();

    public CoreEndpoints(Core core) {
        this.core = core;
    }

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
                    core.getDatabase().saveRoutine(source).join();
                    yield null;
                }

                case "compileRoutine" -> {
                    var source = mapper.treeToValue(
                        request.arguments(), RoutineSource.class
                    );
                    core.getDatabase().saveRoutine(source).join();
                    yield core.getRoutineCompiler().compile(source);
                }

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

    private RunDTO getRun(UUID id) {
        return core.getDatabase().getRun(id);
    }

    private List<RunDTO> getActiveRuns() {
        return core.getRunExecutor().getActiveRuns().stream()
            .map(Run::getId)
            .map(core.getDatabase()::getRun)
            .filter(Objects::nonNull)
            .toList();
    }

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
