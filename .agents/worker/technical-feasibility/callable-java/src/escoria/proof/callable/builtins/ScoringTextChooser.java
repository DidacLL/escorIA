package escoria.proof.callable.builtins;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.RuntimeBindings;
import escoria.proof.callable.families.ChooseText;
import escoria.proof.callable.families.TextChoiceRequest;
import java.util.Locale;
import java.util.Optional;

public final class ScoringTextChooser
        extends Operation<TextChoiceRequest, Optional<String>>
        implements ChooseText {
    public ScoringTextChooser(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected Optional<String> execute(TextChoiceRequest input) {
        String[] tokens = input.criterion().toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        String best = null;
        int bestScore = 0;
        for (String candidate : input.candidates()) {
            String lower = candidate.toLowerCase(Locale.ROOT);
            int score = 0;
            for (String token : tokens) {
                if (!token.isEmpty() && lower.contains(token)) {
                    score++;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        if (best != null) {
            reportEffect("scored winner with " + bestScore + " token hits");
        }
        return Optional.ofNullable(best);
    }
}
