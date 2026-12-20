package escoria.routines;

import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.PairAssignment;
import escoria.families.TextSimilarity;
import escoria.operations.similarity.LexicalSimilarity;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Computes pairwise lexical similarity weights above {@code minWeight} and assigns via {@link PairAssignment#best()}. */
public class SimilarityAssignmentRoutine extends Routine<SimilarityAssignmentRoutine.Input, PairAssignment.Result> {

    public record Input(List<String> leftItems, List<String> rightItems, double minWeight) {}

    public SimilarityAssignmentRoutine(Core core) {
        super(core);
    }

    @Override
    public PairAssignment.Result execute(Input input, Consumer<PairAssignment.Result> output) {
        if (input == null) {
            throw new IllegalArgumentException("Input is required.");
        }
        if (!Double.isFinite(input.minWeight()) || input.minWeight() <= 0.0) {
            throw new IllegalArgumentException("minWeight must be finite and positive.");
        }
        var leftItems = new ArrayList<>(new LinkedHashSet<>(
            input.leftItems() == null ? List.<String>of() : input.leftItems()));
        var rightItems = new ArrayList<>(new LinkedHashSet<>(
            input.rightItems() == null ? List.<String>of() : input.rightItems()));
        for (String item : leftItems) {
            Objects.requireNonNull(item, "leftItems must not contain null elements.");
        }
        for (String item : rightItems) {
            Objects.requireNonNull(item, "rightItems must not contain null elements.");
        }

        var similarity = new LexicalSimilarity(core);
        var weights = new ArrayList<PairAssignment.PairWeight>();
        for (String left : leftItems) {
            for (String right : rightItems) {
                double score = similarity.execute(new TextSimilarity.Input(left, right), ignored -> {}).score();
                if (score >= input.minWeight()) {
                    weights.add(new PairAssignment.PairWeight(left, right, score));
                }
            }
        }
        return core.run(PairAssignment.best(), new PairAssignment.Input(leftItems, rightItems, weights)).await();
    }
}
