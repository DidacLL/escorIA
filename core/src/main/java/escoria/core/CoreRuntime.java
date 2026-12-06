package escoria.core;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.CheckedWork;
import escoria.callable.Operation;
import escoria.callable.OperationLookup;
import escoria.callable.RuntimeBindings;

import java.nio.file.Path;
import java.util.logging.Logger;

import static escoria.protocol.LocalProtocol.requireObject;
import static escoria.protocol.LocalProtocol.requireText;

final class CoreRuntime implements RuntimeBindings {
    private static final Logger LOG = Logger.getLogger(CoreRuntime.class.getName());
    private final Operations operations = new Operations(this);

    @Override
    public OperationLookup operations() {
        return operations;
    }

    ObjectNode list() {
        var result = JsonNodeFactory.instance.objectNode();
        var available = result.putArray("operations");
        for (var entry : operations.entries()) {
            available.addObject().put("operationId", entry.id()).put("name", entry.name())
                    .put("description", entry.description()).put("inputType", entry.inputType().getName())
                    .put("outputType", entry.outputType().getName()).putNull("family").put("available", true);
        }
        result.set("families", Families.describe(operations.entries()));
        return result;
    }

    CheckedWork<?> prepare(ObjectNode params) {
        if (params.has("family") || params.has("implementationId")) {
            throw new IllegalArgumentException("The initial repertoire has no installed family member");
        }
        var entry = operations.resolve(requireText(params, "operationId"));
        var arguments = requireObject(params, "arguments");
        var input = acquire(entry, arguments);
        return () -> entry.call(input);
    }

    private static Object acquire(Operations.Entry<?, ?> entry, ObjectNode arguments) {
        if (entry.inputType() == Path.class) {
            var input = Path.of(requireText(arguments, "input"));
            if (!input.isAbsolute()) throw new IllegalArgumentException("Expected an absolute path for " + entry.id());
            return input;
        }
        throw new IllegalArgumentException("No direct input conversion for " + entry.inputType().getName());
    }

    @Override
    public <I, O> O observe(Operation<I, O> operation, I input, CheckedWork<O> body) throws Exception {
        String source = operation.getClass().getName();
        recordObservation(() -> LOG.entering(source, "execute", input));
        try {
            O result = body.run();
            recordObservation(() -> LOG.exiting(source, "execute", result));
            return result;
        } catch (Exception | Error failure) {
            recordObservation(() -> LOG.throwing(source, "execute", failure));
            throw failure;
        }
    }

    @Override
    public void reportEffect(String description) {
        recordObservation(() -> LOG.info(description));
    }

    private static void recordObservation(Runnable log) {
        try {
            log.run();
        } catch (RuntimeException failure) {
            System.err.println("Operation observation failed: " + failure);
        }
    }
}
