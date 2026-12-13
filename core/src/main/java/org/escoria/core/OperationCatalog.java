package org.escoria.core;

import com.fasterxml.jackson.databind.JavaType;
import org.escoria.protocol.LocalProtocol.OperationDescription;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.escoria.protocol.LocalProtocol.JSON;

/** Keeps constructed Operations and resolves the input and output in their Java contract. */
final class OperationCatalog {
    record Entry(Operation<Object, Object> operation, JavaType input, OperationDescription description) {}

    private final Map<String, Entry> entries = new LinkedHashMap<>();

    @SuppressWarnings("unchecked")
    void add(Operation<?, ?> operation) {
        Class<?> implementation = operation.getClass();
        JavaType contract = JSON.getTypeFactory().constructType(implementation).findSuperType(Operation.class);
        if (contract == null || contract.containedTypeCount() != 2) {
            throw new IllegalArgumentException("Operation must declare its input and output types: " + implementation.getName());
        }
        JavaType input = contract.containedTypeOrUnknown(0);
        JavaType output = contract.containedTypeOrUnknown(1);
        String id = implementation.getName();
        var description = new OperationDescription(id, input.toCanonical(), output.toCanonical());
        var entry = new Entry((Operation<Object, Object>) operation, input, description);
        if (entries.putIfAbsent(id, entry) != null) throw new IllegalArgumentException("Duplicate Operation: " + id);
    }

    Entry get(String id) {
        Entry entry = entries.get(id);
        if (entry == null) throw new IllegalArgumentException("Unknown Operation: " + id);
        return entry;
    }

    List<OperationDescription> descriptions() {
        return entries.values().stream().map(Entry::description).toList();
    }
}
