package escoria.operations.matching;

import escoria.families.PairAssignment;
import escoria.families.PairAssignment.PairWeight;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;


record CandidatePairs(Set<String> left, Set<String> right, List<PairWeight> eligible) {

    static CandidatePairs from(PairAssignment.Input input) {
        java.util.Objects.requireNonNull(input, "input");
        var left = new LinkedHashSet<>(input.leftItems() == null ? List.<String>of() : input.leftItems());
        var right = new LinkedHashSet<>(input.rightItems() == null ? List.<String>of() : input.rightItems());
        var eligible = new ArrayList<PairWeight>();
        if (input.weights() != null) {
            for (var pair : input.weights()) {
                if (pair == null) {
                    throw new IllegalArgumentException("Pair weight entry must not be null.");
                }
                if (!Double.isFinite(pair.weight())) {
                    throw new IllegalArgumentException("A pair weight must be finite.");
                }
                if (pair.weight() > 0.0 && left.contains(pair.left()) && right.contains(pair.right())) {
                    eligible.add(pair);
                }
            }
        }
        return new CandidatePairs(left, right, eligible);
    }

    PairAssignment.Result result(List<PairWeight> matched) {
        var usedLeft = new HashSet<String>();
        var usedRight = new HashSet<String>();
        double total = 0.0;
        for (var pair : matched) {
            usedLeft.add(pair.left());
            usedRight.add(pair.right());
            total += pair.weight();
        }
        return new PairAssignment.Result(total, List.copyOf(matched),
            left.stream().filter(item -> !usedLeft.contains(item)).toList(),
            right.stream().filter(item -> !usedRight.contains(item)).toList());
    }
}
