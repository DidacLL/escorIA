package escoria.core;

import escoria.callable.Operation;
import escoria.callable.OperationCall;
import escoria.callable.OperationLookup;
import escoria.callable.RuntimeBindings;
import escoria.callable.computer.OwnerChoice;
import escoria.callable.computer.OwnerChoiceRequest;
import escoria.callable.computer.OwnerQuestion;
import escoria.callable.files.FileInfo;
import escoria.core.files.FileProperties;
import escoria.core.semantic.DebertaEntailment;
import escoria.core.semantic.E5Encoder;
import escoria.core.text.LocalLlama;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

final class Operations implements OperationLookup, AutoCloseable {
    record Entry<I, O>(String id, String name, String description, Class<I> inputType,
                       Class<O> outputType, Operation<I, O> operation, String unavailableReason) {
        Entry(String id, String name, String description, Class<I> inputType,
              Class<O> outputType, Operation<I, O> operation) {
            this(id, name, description, inputType, outputType, operation, null);
        }

        boolean available() {
            return unavailableReason == null;
        }

        O call(Object input) throws Exception {
            return operation.call(inputType.cast(input));
        }
    }

    private final Map<String, Entry<?, ?>> byId = new LinkedHashMap<>();
    private final Map<Operation<?, ?>, Entry<?, ?>> byInstance = new IdentityHashMap<>();
    private final Settings settings;
    private final E5Encoder encoder;
    private final DebertaEntailment entailment;
    private final LocalLlama llama;

    Operations(RuntimeBindings bindings, Settings settings, OwnerInteractions interactions) {
        this.settings = settings;
        register(new Entry<>("files.properties", "File properties",
                "Read the kind, size and timestamps of a local path.",
                Path.class, FileInfo.class, new FileProperties(bindings)));
        register(new Entry<>("owner.ask", "Ask the owner", "Ask a question and return the owner's reply.",
                OwnerQuestion.class, String.class, new OwnerAsk(bindings, interactions::requestOwner)));
        register(new Entry<>("owner.choose", "Ask the owner to choose",
                "Ask the owner to select one of the supplied alternatives.",
                OwnerChoiceRequest.class, OwnerChoice.class, new OwnerChoose(bindings)));
        LexicalOperations.register(this, bindings, settings);
        LearningOperations.register(this, bindings, settings);
        var e5 = E5Operations.register(this, bindings, settings);
        encoder = e5.encoder();
        entailment = EvidenceJudgmentOperations.register(this, bindings, settings);
        TextOperations.register(this, bindings, settings, e5);
        llama = LocalLanguageOperations.register(this, bindings, settings);
    }

    @FunctionalInterface
    interface Body<I, O> {
        O execute(I input) throws Exception;
    }

    <I, O> void register(RuntimeBindings bindings, String id, String name, String description, Class<I> inputType,
                         Class<O> outputType, Body<I, O> body) {
        register(bindings, id, name, description, inputType, outputType, body, null);
    }

    <I, O> void register(RuntimeBindings bindings, String id, String name, String description, Class<I> inputType,
                         Class<O> outputType, Body<I, O> body, String unavailableReason) {
        register(new Entry<>(id, name, description, inputType, outputType, new Operation<I, O>(bindings) {
            @Override
            protected O execute(I input) throws Exception {
                return body.execute(input);
            }
        }, unavailableReason));
    }

    /** Registration occurs during startup, before any client can resolve a reference. */
    <I, O> void register(Entry<I, O> entry) {
        if (entry.id().isBlank() || byId.containsKey(entry.id()) || byInstance.containsKey(entry.operation())) {
            throw new IllegalArgumentException("Invalid or duplicate Operation registration: " + entry.id());
        }
        var family = Families.forOperation(entry.operation());
        if (family != null && (family.inputType() != entry.inputType() || family.outputType() != entry.outputType())) {
            throw new IllegalArgumentException("Incompatible declaration for " + family.family().getName()
                    + ": " + entry.id());
        }
        byId.put(entry.id(), entry);
        byInstance.put(entry.operation(), entry);
    }

    Collection<Entry<?, ?>> entries() {
        return byId.values();
    }

    Entry<?, ?> entryOf(Operation<?, ?> operation) {
        return byInstance.get(operation);
    }

    Entry<?, ?> resolve(String id) {
        var entry = byId.get(id);
        if (entry == null) throw new IllegalArgumentException("Unknown Operation: " + id);
        if (!entry.available()) {
            throw new IllegalArgumentException("Unavailable Operation " + id + ": " + entry.unavailableReason());
        }
        return entry;
    }

    Entry<?, ?> select(Class<? extends OperationCall<?, ?>> family, String implementationId) {
        if (implementationId != null) return compatible(implementationId, family);

        var preference = settings.preferred(family.getName());
        if (preference != null) {
            try {
                return compatible(preference, family);
            } catch (IllegalArgumentException reason) {
                throw new IllegalArgumentException("Saved preference for " + family.getName() + ": "
                        + reason.getMessage(), reason);
            }
        }

        var members = entries().stream().filter(Entry::available)
                .filter(entry -> family.isInstance(entry.operation())).toList();
        if (members.isEmpty()) throw new IllegalArgumentException("No available member of " + family.getName());
        if (members.size() > 1) throw new IllegalArgumentException("Select an implementation of " + family.getName());
        return members.getFirst();
    }

    private Entry<?, ?> compatible(String id, Class<? extends OperationCall<?, ?>> contract) {
        var entry = resolve(id);
        if (!contract.isInstance(entry.operation())) {
            throw new IllegalArgumentException(id + " does not implement " + contract.getName());
        }
        return entry;
    }

    @Override
    public <F extends OperationCall<?, ?>> F require(String id, Class<F> contract) {
        return contract.cast(compatible(id, contract).operation());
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
        return contract.cast(select(contract, null).operation());
    }

    @Override
    public void close() throws IOException {
        try (encoder; entailment; llama) {
            // Close local model resources even if one of them fails.
        }
    }
}
