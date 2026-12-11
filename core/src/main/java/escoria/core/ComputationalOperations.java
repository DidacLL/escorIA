package escoria.core;

import escoria.callable.RuntimeBindings;
import escoria.core.semantic.DebertaEntailment;
import escoria.core.semantic.E5Encoder;

import java.io.IOException;

final class ComputationalOperations implements AutoCloseable {
    private final E5Encoder encoder;
    private final DebertaEntailment entailment;

    ComputationalOperations(Operations operations, RuntimeBindings bindings, Settings settings) {
        LexicalOperations.register(operations, bindings, settings);
        LearningOperations.register(operations, bindings, settings);
        var e5 = E5Operations.register(operations, bindings, settings);
        encoder = e5.encoder();
        entailment = EvidenceJudgmentOperations.register(operations, bindings, settings);
        TextOperations.register(operations, bindings, settings, e5);
    }

    @Override
    public void close() throws IOException {
        try (encoder; entailment) {
            // Close local model resources even if one of them fails.
        }
    }
}
