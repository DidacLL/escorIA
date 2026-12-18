package escoria.core;

import java.util.UUID;
import java.util.List;
import java.util.Comparator;

import escoria.protocol.OperationDTO;
import escoria.protocol.FamilyDTO;

import escoria.protocol.Request;
import escoria.protocol.Response;
import escoria.protocol.RunRequest;
import escoria.protocol.RunDTO;
import escoria.protocol.RoutineSource;

import tools.jackson.databind.JsonNode;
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
        var families = core.getFamilies().keySet();

        return core.getOperations().entrySet().stream()
            .map(entry -> {
                var type = entry.getKey();
                var contract = entry.getValue();

                return new OperationDTO(
                    type.getName(),
                    contract.containedType(0).toCanonical(),
                    contract.containedType(1).toCanonical(),
                    families.stream()
                        .filter(family -> family.isAssignableFrom(type))
                        .map(Class::getName)
                        .sorted()
                        .toList()
                );
            })
            .sorted(Comparator.comparing(OperationDTO::className))
            .toList();
    }

    private List<FamilyDTO> getFamilies() {
        return core.getFamilies().entrySet().stream()
            .map(entry -> {
                var types = entry.getValue().getActualTypeArguments();

                return new FamilyDTO(
                    entry.getKey().getName(),
                    types[0].getTypeName(),
                    types[1].getTypeName()
                );
            })
            .sorted(Comparator.comparing(FamilyDTO::className))
            .toList();
    }

    private RunDTO describe(Run run) {
        var operation = run.getOperation();

        synchronized (operation) {
            var exception = run.getException();

            return new RunDTO(
                run.getId(),
                operation.getClass().getName(),
                mapper.valueToTree(operation.getInput()),
                operation.getIntermediateOutputs().stream()
                    .map(value -> mapper.<JsonNode>valueToTree(value))
                    .toList(),
                mapper.valueToTree(operation.getOutput()),
                run.getStartedAt(),
                run.getFinishedAt(),
                exception == null ? null : exception.toString(),
                null
            );
        }
    }

    private RunDTO getRun(UUID id) {
        var executor = core.getRunExecutor();
        var run = executor.getRun(id);

        if (run != null) {
            synchronized (run.getOperation()) {
                if (executor.getRun(id) == run) {
                    return describe(run);
                }
            }
        }

        return core.getDatabase().getRun(id);
    }

    private List<RunDTO> getActiveRuns() {
        return core.getRunExecutor().getActiveRuns().stream()
            .map(Run::getId)
            .map(this::getRun)
            .filter(java.util.Objects::nonNull)
            .toList();
    }

    private UUID run(RunRequest request) {

        var entry = core.getOperations().entrySet().stream()
            .filter(e -> e.getKey().getName()
                .equals(request.operationClass()))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException(
                "Unknown Operation: " + request.operationClass()
            ));

        var type = entry.getKey();
        var inputType = entry.getValue().containedType(0);

        Object input = mapper.convertValue(
            request.input(),
            inputType
        );

        return run(type, input);
    }

    @SuppressWarnings("unchecked")
    private UUID run(Class<? extends Operation<?, ?>> type, Object input) {
        return core.run((Class<? extends Operation<Object, Object>>) (Class<?>) type, input);
    }
}
