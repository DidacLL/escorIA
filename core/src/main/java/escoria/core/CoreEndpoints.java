package escoria.core;

import java.util.UUID;

import escoria.protocol.Request;
import escoria.protocol.Response;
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

    private UUID run(RunRequest request)
        throws ReflectiveOperationException {

        var entry = core.getOperations().entrySet().stream()
            .filter(e -> e.getKey().getName()
                .equals(request.operationClass()))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException(
                "Unknown Operation: " + request.operationClass()
            ));

        var type = entry.getKey();
        var inputType = entry.getValue().containedType(0);

        var constructor = type.getDeclaredConstructor(Core.class);

        if (!constructor.trySetAccessible()) {
            throw new IllegalAccessException(
                "Cannot access constructor: " + type.getName()
            );
        }

        var operation = constructor.newInstance(core);

        Object input = mapper.convertValue(
            request.input(),
            inputType
        );

        return run(operation, input);
    }

    @SuppressWarnings("unchecked")
    private <I, O> UUID run(
        Operation<I, O> operation,
        Object input
    ) {
        return core.run(operation, (I) input);
    }
}
