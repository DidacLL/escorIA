package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.matching.GreedyWeightedMatch;
import escoria.operations.matching.WeightedMatch;

import java.util.List;

/**
 * Semantically independent one-to-one weighted bipartite assignment between opaque left and right
 * item identifiers.
 *
 * <p>Every implementation operates purely on the supplied graph weights without interpreting item
 * names (see {@code ExactKeyMatch} for standalone normalized key equality matching).
 */
public interface PairAssignment extends Family<PairAssignment.Input, PairAssignment.Result> {

    record PairWeight(String left, String right, double weight) {}

    /** Only finite positive weights for supplied items are eligible. Repeated items represent one item. */
    record Input(List<String> leftItems, List<String> rightItems, List<PairWeight> weights) {}

    /** The total is the sum of the weights of the returned pairs. */
    record Result(
        double totalWeight,
        List<PairWeight> matches,
        List<String> unmatchedLeft,
        List<String> unmatchedRight
    ) {}

    /** Fastest general bipartite assignment: single-pass greedy highest-weight selection. */
    static Class<? extends Operation<Input, Result>> fastest() {
        return GreedyWeightedMatch.class;
    }

    /** Optimal maximum-weight bipartite matching via JGraphT. */
    static Class<? extends Operation<Input, Result>> best() {
        return WeightedMatch.class;
    }

    /** Low-overhead default for general weighted graphs. */
    static Class<? extends Operation<Input, Result>> adaptive() {
        return GreedyWeightedMatch.class;
    }
}
