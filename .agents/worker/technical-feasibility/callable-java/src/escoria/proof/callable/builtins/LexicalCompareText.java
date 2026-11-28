package escoria.proof.callable.builtins;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.RuntimeBindings;
import escoria.proof.callable.families.CompareText;
import escoria.proof.callable.families.ComparisonPair;
import escoria.proof.callable.families.ComparisonScore;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class LexicalCompareText
        extends Operation<ComparisonPair<String>, ComparisonScore>
        implements CompareText {
    public LexicalCompareText(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected ComparisonScore execute(ComparisonPair<String> input) {
        Set<String> leftWords = tokenize(input.left());
        Set<String> rightWords = tokenize(input.right());
        Set<String> intersection = new HashSet<>(leftWords);
        intersection.retainAll(rightWords);
        Set<String> union = new HashSet<>(leftWords);
        union.addAll(rightWords);
        double jaccard = union.isEmpty() ? 1.0 : (double) intersection.size() / union.size();
        return new ComparisonScore(jaccard, "jaccard-tokens:" + intersection.size() + "/" + union.size());
    }

    private static Set<String> tokenize(String text) {
        String normalized = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(Arrays.asList(normalized.split("\\s+")));
    }
}
