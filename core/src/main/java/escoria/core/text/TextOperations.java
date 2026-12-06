package escoria.core.text;

import escoria.callable.RuntimeBindings;
import escoria.core.Operations;
import escoria.core.Settings;

import java.util.function.Consumer;

/** Registrar seam for Plan D text transformation Operations (populated in M3). */
public final class TextOperations {
    private TextOperations() {}

    public static void register(
            Consumer<Operations.Entry<?, ?>> register,
            RuntimeBindings bindings,
            Settings settings,
            QwenLocalGenerator qwen) {
        // Operations registered in Milestone M3.
    }
}
