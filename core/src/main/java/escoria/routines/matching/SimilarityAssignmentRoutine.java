package escoria.routines.matching;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.PairAssignment;
import escoria.families.TextScoreMatrix;
import escoria.operations.similarity.LexicalScoreMatrix;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Computes pairwise lexical similarity weights above {@code minWeight} and assigns via {@link PairAssignment#best()}. */
@Describe(title = "Lexical Similarity Assignment", value = "Scores pairwise lexical similarity between two text lists and finds the optimal one-to-one assignment.")
public class SimilarityAssignmentRoutine extends Routine<SimilarityAssignmentRoutine.Input, PairAssignment.Result> {

    @Describe("Two text lists and a minimum lexical similarity threshold for one-to-one assignment.")
    public record Input(
        @Describe("Left-side items to match.") List<String> leftItems,
        @Describe("Right-side items to match.") List<String> rightItems,
        @Describe("Minimum positive Jaccard similarity required to consider a pair.") double minWeight
    ) {}

    public SimilarityAssignmentRoutine(Core core) {
        super(core);
    }

    @Override
    protected PairAssignment.Result execute(Input input, Consumer<PairAssignment.Result> output) {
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

        // Stage 1: compute the full MxN lexical similarity matrix in one O(M+N)-tokenized batch.
        TextScoreMatrix.Result matrix = core.run(
            LexicalScoreMatrix.class,
            new TextScoreMatrix.Input(leftItems, rightItems)
        ).await();
        double[][] scores = matrix.scores();

        // Stage 2: keep only edges meeting minWeight and delegate optimal assignment to PairAssignment.
        var weights = new ArrayList<PairAssignment.PairWeight>();
        for (int i = 0; i < leftItems.size(); i++) {
            String left = leftItems.get(i);
            for (int j = 0; j < rightItems.size(); j++) {
                double score = scores[i][j];
                if (score >= input.minWeight()) {
                    weights.add(new PairAssignment.PairWeight(left, rightItems.get(j), score));
                }
            }
        }
        return core.run(PairAssignment.best(), new PairAssignment.Input(leftItems, rightItems, weights)).await();
    }
}
