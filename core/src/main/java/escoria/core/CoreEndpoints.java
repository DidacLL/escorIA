package escoria.core;

import java.util.UUID;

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

    private RunDTO getRun(UUID id) {
        Run run = core.getRun(id);

        if (run != null) {
            var operation = run.getOperation();

            synchronized (operation) {
                if (core.getRun(id) == run) {
                    var exception = run.getException();

                    return new RunDTO(
                        id,
                        operation.getClass().getName(),
                        mapper.valueToTree(operation.getInput()),
                        operation.getIntermediateOutputs().stream()
                            .map(value -> mapper.<JsonNode>valueToTree(value))
                            .toList(),
                        mapper.valueToTree(operation.getOutput()),
                        run.getStartedAt(),
                        run.getFinishedAt(),
                        exception == null ? null : exception.toString(),
                        null // Checkpoint information belongs to the recorded Run.
                    );
                }
            }
        }

        return core.getDatabase().getRun(id);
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
