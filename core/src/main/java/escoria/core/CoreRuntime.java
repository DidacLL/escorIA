package escoria.core;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.CheckedWork;
import escoria.callable.Operation;
import escoria.callable.OperationLookup;
import escoria.callable.RuntimeBindings;
import escoria.core.semantic.E5Encoder;
import escoria.core.text.QwenLocalGenerator;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;

import static escoria.protocol.LocalProtocol.requireObject;
import static escoria.protocol.LocalProtocol.requireText;

final class CoreRuntime implements RuntimeBindings, AutoCloseable {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private final Settings settings;
    private final E5Encoder e5Encoder;
    private final QwenLocalGenerator qwenGenerator;
    private final ExecutionTrace trace;
    private final OwnerInteractions interactions;
    private final Operations operations;
    private final RoutineStore routines;

    CoreRuntime(Path applicationData, Consumer<ObjectNode> events) throws IOException {
        var directory = applicationData.toAbsolutePath().normalize();
        settings = new Settings(directory);
        PlanDSettings.register(settings);
        e5Encoder = new E5Encoder(settings);
        qwenGenerator = new QwenLocalGenerator(settings);
        try {
            trace = new ExecutionTrace(new ExecutionLog(directory), events);
            try {
                interactions = new OwnerInteractions(trace);
                operations = new Operations(this, settings, interactions, e5Encoder, qwenGenerator);
                routines = new RoutineStore(directory, this);
                try {
                    routines.loadInto(operations);
                } catch (IOException | RuntimeException | Error failure) {
                    closeQuietly(routines, failure);
                    throw failure;
                }
            } catch (IOException | RuntimeException | Error failure) {
                closeQuietly(trace, failure);
                throw failure;
            }
        } catch (IOException | RuntimeException | Error failure) {
            closeQuietly(qwenGenerator, failure);
            closeQuietly(e5Encoder, failure);
            throw failure;
        }
    }

    private static void closeQuietly(AutoCloseable resource, Throwable primary) {
        try {
            resource.close();
        } catch (Throwable closeFailure) {
            primary.addSuppressed(closeFailure);
        }
    }

    @Override
    public OperationLookup operations() {
        return operations;
    }

    E5Encoder e5Encoder() {
        return e5Encoder;
    }

    ObjectNode request(String method, ObjectNode params) throws IOException {
        return switch (method) {
            case "operation.list" -> list();
            case "execution.list" -> trace.list();
            case "execution.inspect" -> trace.inspect(requireText(params, "executionId"));
            case "interaction.pending" -> interactions.list();
            case "interaction.reply" -> interactions.reply(params);
            case "routine.list" -> routines.list();
            case "routine.get" -> routines.get(params);
            case "routine.save" -> routines.save(params);
            case "settings.get" -> settings.get(params);
            case "settings.save" -> settings.save(params);
            default -> throw new IllegalArgumentException("Unknown method: " + method);
        };
    }

    private ObjectNode list() {
        var result = JSON.objectNode();
        var registrations = result.putArray("operations");
        for (var entry : operations.entries()) {
            var family = Families.forOperation(entry.operation());
            var item = registrations.addObject().put("operationId", entry.id()).put("name", entry.name())
                    .put("description", entry.description()).put("inputType", entry.inputType().getName())
                    .put("outputType", entry.outputType().getName()).put("available", entry.available())
                    .put("family", family == null ? null : family.family().getName());
            if (!entry.available()) item.put("reason", entry.unavailableReason());
        }
        result.set("families", Families.describe(operations.entries(), settings));
        return result;
    }

    final class Invocation {
        private final ExecutionTrace.Execution execution;
        private final CheckedWork<?> invoke;

        Invocation(ExecutionTrace.Execution execution, CheckedWork<?> invoke) {
            this.execution = execution;
            this.invoke = invoke;
        }

        String executionId() {
            return execution.id();
        }

        void run() {
            trace.run(execution, invoke);
        }
    }

    Invocation prepare(ObjectNode params) throws IOException {
        Operations.Entry<?, ?> entry;
        if (params.has("operationId") && !params.has("family") && !params.has("implementationId")) {
            entry = operations.resolve(requireText(params, "operationId"));
        } else if (params.has("family") && !params.has("operationId")) {
            var family = Families.resolve(requireText(params, "family")).family();
            String explicit = params.has("implementationId") ? requireText(params, "implementationId") : null;
            entry = operations.select(family, explicit);
        } else {
            throw new IllegalArgumentException("Specify an operationId or a family with an optional implementationId");
        }

        var input = DirectInput.acquire(entry.inputType(), requireObject(params, "arguments"));
        if ("files.properties".equals(entry.id()) && !((Path) input).isAbsolute()) {
            throw new IllegalArgumentException("Expected an absolute path for files.properties");
        }
        var execution = trace.reserve(entry.id(), entry.name());
        return new Invocation(execution, () -> entry.call(input));
    }

    @Override
    public <I, O> O observe(Operation<I, O> operation, I input, CheckedWork<O> body) throws Exception {
        var entry = operations.entryOf(operation);
        String id = entry == null ? operation.getClass().getName() : entry.id();
        String name = entry == null ? operation.getClass().getSimpleName() : entry.name();
        return trace.observe(id, name, input, body);
    }

    @Override
    public void reportEffect(String description) {
        trace.effect(description);
    }

    @Override
    public void close() throws IOException {
        Throwable failure = null;
        for (AutoCloseable resource : new AutoCloseable[]{qwenGenerator, e5Encoder, routines, trace}) {
            try {
                resource.close();
            } catch (Throwable next) {
                if (failure == null) {
                    failure = next;
                } else {
                    failure.addSuppressed(next);
                }
            }
        }
        if (failure != null) {
            if (failure instanceof IOException io) throw io;
            if (failure instanceof RuntimeException runtime) throw runtime;
            if (failure instanceof Error error) throw error;
            throw new IOException("Failed closing CoreRuntime", failure);
        }
    }
}
