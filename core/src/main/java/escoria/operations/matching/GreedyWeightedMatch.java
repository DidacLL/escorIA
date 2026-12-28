package escoria.operations.matching;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.PairAssignment;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.function.Consumer;

/** Builds an assignment by taking the highest-weight remaining compatible pair. */
@Describe(title = "Greedy Assignment", advanced = true, value = "Pairs items from two lists quickly by picking the highest-scoring available matches first.")
public class GreedyWeightedMatch extends Operation<PairAssignment.Input, PairAssignment.Result>
    implements PairAssignment {

    public GreedyWeightedMatch(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        var candidates = CandidatePairs.from(input);
        var ordered = new ArrayList<>(candidates.eligible());
        // Stable ordering makes supplied pair order the tie-break for equal weights.
        ordered.sort(Comparator.comparingDouble(PairWeight::weight).reversed());

        var usedLeft = new HashSet<String>();
        var usedRight = new HashSet<String>();
        var matches = new ArrayList<PairWeight>();
        for (var pair : ordered) {
            if (!usedLeft.contains(pair.left()) && !usedRight.contains(pair.right())) {
                matches.add(pair);
                usedLeft.add(pair.left());
                usedRight.add(pair.right());
            }
        }
        return candidates.result(matches);
    }
}
