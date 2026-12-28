package escoria.operations.matching;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.PairAssignment;
import escoria.families.PairAssignment.PairWeight;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Standalone one-to-one matching by normalized key equality between two collections.
 *
 * <p>Kept standalone rather than inside {@link PairAssignment} because it interprets item names
 * (requiring normalized key equality), whereas {@link PairAssignment} is strictly semantically
 * independent of item names and operates only on supplied edge weights.
 */
@Describe(title = "Exact Key Match", advanced = true, value = "Pairs items from two lists one-to-one when their names match after ignoring case and spacing.")
public class ExactKeyMatch extends Operation<ExactKeyMatch.Input, PairAssignment.Result> {

    public record Input(List<String> leftItems, List<String> rightItems) {}

    public ExactKeyMatch(Core core) {
        super(core);
    }

    @Override
    protected PairAssignment.Result execute(Input input, Consumer<PairAssignment.Result> output) {
        Objects.requireNonNull(input, "input");
        var left = new LinkedHashSet<>(input.leftItems() == null ? List.<String>of() : input.leftItems());
        var right = new LinkedHashSet<>(input.rightItems() == null ? List.<String>of() : input.rightItems());

        // Index right items by normalized key, preserving first-seen encounter order for tie-breaking.
        var rightByKey = new HashMap<String, List<String>>();
        for (String rightItem : right) {
            if (rightItem != null) {
                rightByKey.computeIfAbsent(normalizeKey(rightItem), ignored -> new ArrayList<>()).add(rightItem);
            }
        }

        var usedLeft = new HashSet<String>();
        var usedRight = new HashSet<String>();
        var matches = new ArrayList<PairWeight>();
        for (String leftItem : left) {
            if (leftItem == null) {
                continue;
            }
            List<String> candidates = rightByKey.get(normalizeKey(leftItem));
            if (candidates == null) {
                continue;
            }
            for (String rightItem : candidates) {
                if (!usedRight.contains(rightItem)) {
                    matches.add(new PairWeight(leftItem, rightItem, 1.0));
                    usedLeft.add(leftItem);
                    usedRight.add(rightItem);
                    break;
                }
            }
        }

        return new PairAssignment.Result(
                matches.size(),
                List.copyOf(matches),
                left.stream().filter(item -> !usedLeft.contains(item)).toList(),
                right.stream().filter(item -> !usedRight.contains(item)).toList()
        );
    }

    private static String normalizeKey(String value) {
        return TextProcessing.normalize(value).strip();
    }
}
