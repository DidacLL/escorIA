package escoria.core.semantic;

import escoria.callable.RuntimeBindings;
import escoria.core.Operations;
import escoria.core.Settings;
import escoria.core.text.QwenLocalGenerator;

import java.util.function.Consumer;

/** Registrar seam for Plan D semantic selection Operations (populated in M2). */
public final class SemanticOperations {
    private SemanticOperations() {}

    public static void register(
            Consumer<Operations.Entry<?, ?>> register,
            RuntimeBindings bindings,
            Settings settings,
            E5Encoder e5,
            QwenLocalGenerator qwen) {
        // Operations registered in Milestone M2.
    }
}
