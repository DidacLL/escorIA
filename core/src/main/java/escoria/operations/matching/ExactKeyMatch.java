package escoria.operations.matching;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.PairAssignment;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Matches eligible candidate pairs one-to-one where the normalized left and right keys are equal,
 * selecting the highest eligible weight per item with input-order tie-breaking.
 */
public class ExactKeyMatch extends Operation<PairAssignment.Input, PairAssignment.Result>
        implements PairAssignment {

    public ExactKeyMatch(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input");
        var candidates = CandidatePairs.from(input);
        var exactPairs = new ArrayList<PairWeight>();
        for (var pair : candidates.eligible()) {
            if (normalizeKey(pair.left()).equals(normalizeKey(pair.right()))) {
                exactPairs.add(pair);
            }
        }
        // Stable sort preserves input order as tie-breaker for equal eligible weights.
        exactPairs.sort(Comparator.comparingDouble(PairWeight::weight).reversed());

        var usedLeft = new HashSet<String>();
        var usedRight = new HashSet<String>();
        var matches = new ArrayList<PairWeight>();
        for (var pair : exactPairs) {
            if (!usedLeft.contains(pair.left()) && !usedRight.contains(pair.right())) {
                matches.add(pair);
                usedLeft.add(pair.left());
                usedRight.add(pair.right());
            }
        }
        return candidates.result(matches);
    }

    private static String normalizeKey(String value) {
        return TextProcessing.normalize(value).strip();
    }
}
