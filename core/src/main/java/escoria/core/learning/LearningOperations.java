package escoria.core.learning;

import escoria.callable.RuntimeBindings;
import escoria.core.Operations;
import escoria.core.Settings;

import java.util.function.Consumer;

/** Registrar seam for Plan D learning and structural Operations (populated in M4). */
public final class LearningOperations {
    private LearningOperations() {}

    public static void register(
            Consumer<Operations.Entry<?, ?>> register,
            RuntimeBindings bindings,
            Settings settings) {
        // Operations registered in Milestone M4.
    }
}
