package escoria.families;

import escoria.core.Describe;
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
    @Describe("Left and right item sets together with positive candidate edge weights.")
    record Input(
        @Describe("Identifiers on the left side of the assignment.") List<String> leftItems,
        @Describe("Identifiers on the right side of the assignment.") List<String> rightItems,
        @Describe("Candidate (left, right, weight) edges with finite positive weights.") List<PairWeight> weights
    ) {}

    /** The total is the sum of the weights of the returned pairs. */
    @Describe("One-to-one matched pairs, total weight, and any unmatched items.")
    record Result(
        @Describe("Sum of weights of all selected pairs.") double totalWeight,
        @Describe("Selected one-to-one (left, right, weight) pairs.") List<PairWeight> matches,
        @Describe("Left items with no assigned partner.") List<String> unmatchedLeft,
        @Describe("Right items with no assigned partner.") List<String> unmatchedRight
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
