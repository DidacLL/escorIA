package escoria.proof.callable.builtins;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.RuntimeBindings;
import escoria.proof.callable.families.ChooseText;
import escoria.proof.callable.families.TextChoiceRequest;
import java.io.IOException;
import java.util.Optional;

/**
 * Compatible ChooseText implementation that fails at execution time due to a simulated
 * transient resource problem; must propagate failure without silent fallback.
 */
public final class FailingTextChooser
        extends Operation<TextChoiceRequest, Optional<String>>
        implements ChooseText {
    public FailingTextChooser(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected Optional<String> execute(TextChoiceRequest input) throws Exception {
        throw new IOException("simulated model weights unavailable for criterion: " + input.criterion());
    }
}
