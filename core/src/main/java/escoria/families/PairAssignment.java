package escoria.families;

import escoria.core.Family;

import java.util.List;

/** Assigns compatible items one-to-one to obtain a high total weight. */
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
}
