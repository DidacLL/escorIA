package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.EvidenceJudge;
import escoria.toolkit.TextProcessing;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Deterministic lexical/negation baseline for {@link EvidenceJudge}.
 * Useful as a fast, transparent baseline against NLI cross-encoders and local LLMs.
 */
public class LexicalEvidenceJudge extends Operation<EvidenceJudge.Input, EvidenceJudge.Result>
    implements EvidenceJudge {

    private static final Set<String> NEGATIONS = Set.of(
        "not", "no", "never", "none", "cannot", "cant", "without", "false",
        "ni", "mai", "sense", "tampoc", "cap", "nunca", "ningun", "ninguna", "sin"
    );

    public LexicalEvidenceJudge(Core core) {
        super(core);
    }

    @Override
    public EvidenceJudge.Result execute(EvidenceJudge.Input input, Consumer<EvidenceJudge.Result> output) {
        List<String> premiseTokens = TextProcessing.tokenize(input.premise());
        List<String> hypTokens = TextProcessing.tokenize(input.hypothesis());
        if (premiseTokens.isEmpty() || hypTokens.isEmpty()) {
            return new EvidenceJudge.Result(Verdict.NEUTRAL, 0.0, "Empty premise or hypothesis.");
        }

        var premiseSet = new HashSet<>(premiseTokens);
        var hypContent = new HashSet<String>();
        boolean premiseNeg = false;
        boolean hypNeg = false;

        for (String t : premiseTokens) {
            if (NEGATIONS.contains(t)) {
                premiseNeg = true;
            }
        }
        for (String t : hypTokens) {
            if (NEGATIONS.contains(t)) {
                hypNeg = true;
            } else if (t.length() > 2) {
                hypContent.add(t);
            }
        }
        if (hypContent.isEmpty()) {
            hypContent.addAll(hypTokens);
        }

        int matched = 0;
        for (String t : hypContent) {
            if (premiseSet.contains(t)) {
                matched++;
            }
        }
        double overlap = (double) matched / hypContent.size();

        if (overlap < 0.45) {
            return new EvidenceJudge.Result(
                Verdict.NEUTRAL, 1.0 - overlap,
                String.format("Low lexical overlap (%.2f).", overlap)
            );
        }
        if (premiseNeg != hypNeg) {
            return new EvidenceJudge.Result(
                Verdict.CONTRADICTED, overlap,
                String.format("High overlap (%.2f) with polarity mismatch.", overlap)
            );
        }
        return new EvidenceJudge.Result(
            Verdict.SUPPORTED, overlap,
            String.format("High lexical overlap (%.2f) with matching polarity.", overlap)
        );
    }
}
