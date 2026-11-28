package escoria.proof.callable.builtins;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.RuntimeBindings;
import escoria.proof.callable.families.ChooseText;
import escoria.proof.callable.families.TextChoiceRequest;
import java.util.Optional;
import java.util.regex.Pattern;

public final class RegexTextChooser
        extends Operation<TextChoiceRequest, Optional<String>>
        implements ChooseText {
    public RegexTextChooser(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected Optional<String> execute(TextChoiceRequest input) {
        Pattern pattern = Pattern.compile(input.criterion(), Pattern.CASE_INSENSITIVE);
        for (String candidate : input.candidates()) {
            if (pattern.matcher(candidate).find()) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }
}
