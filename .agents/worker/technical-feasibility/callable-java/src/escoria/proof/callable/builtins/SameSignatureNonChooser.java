package escoria.proof.callable.builtins;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.RuntimeBindings;
import escoria.proof.callable.families.TextChoiceRequest;
import java.util.Optional;

/**
 * Standalone Operation with the exact same Java signature as ChooseText,
 * deliberately NOT implementing ChooseText to verify signature match != family conformance.
 */
public final class SameSignatureNonChooser
        extends Operation<TextChoiceRequest, Optional<String>> {
    public SameSignatureNonChooser(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected Optional<String> execute(TextChoiceRequest input) {
        return input.candidates().isEmpty()
                ? Optional.empty()
                : Optional.of(input.candidates().getFirst());
    }
}
