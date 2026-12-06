package escoria.core;

import escoria.callable.Operation;
import escoria.callable.OperationCall;
import escoria.callable.OperationLookup;
import escoria.callable.RuntimeBindings;
import escoria.callable.files.FileInfo;
import escoria.core.files.FileProperties;

import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;

final class Operations implements OperationLookup {
    record Entry<I, O>(String id, String name, String description, Class<I> inputType,
                       Class<O> outputType, Operation<I, O> operation) {
        O call(Object input) throws Exception {
            return operation.call(inputType.cast(input));
        }
    }

    private final Map<String, Entry<?, ?>> byId;

    Operations(RuntimeBindings bindings) {
        var properties = new Entry<>("files.properties", "File properties",
                "Read the kind, size and timestamps of a local path.",
                Path.class, FileInfo.class, new FileProperties(bindings));
        byId = Map.of(properties.id(), properties);
    }

    Collection<Entry<?, ?>> entries() {
        return byId.values();
    }

    Entry<?, ?> resolve(String id) {
        var entry = byId.get(id);
        if (entry == null) throw new IllegalArgumentException("Unknown Operation: " + id);
        return entry;
    }

    @Override
    public <F extends OperationCall<?, ?>> F require(String id, Class<F> contract) {
        var op = resolve(id).operation();
        if (!contract.isInstance(op)) {
            throw new IllegalArgumentException(id + " does not implement " + contract.getName());
        }
        return contract.cast(op);
    }

    @Override
    @SuppressWarnings("unchecked") // Both class tokens are checked against the typed registration.
    public <I, O> OperationCall<I, O> require(String id, Class<I> inputType, Class<O> outputType) {
        var entry = resolve(id);
        if (inputType != entry.inputType() || outputType != entry.outputType()) {
            throw new IllegalArgumentException("Incompatible input or output for " + id);
        }
        return (OperationCall<I, O>) entry.operation();
    }

    @Override
    public <F extends OperationCall<?, ?>> F preferred(Class<F> contract) {
        var members = entries().stream().map(Entry::operation).filter(contract::isInstance).toList();
        if (members.isEmpty()) throw new IllegalArgumentException("No available member of " + contract.getName());
        if (members.size() > 1) throw new IllegalArgumentException("Select an implementation of " + contract.getName());
        return contract.cast(members.getFirst());
    }
}
