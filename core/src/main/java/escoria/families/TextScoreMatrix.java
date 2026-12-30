package escoria.families;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.similarity.LexicalScoreMatrix;

import java.util.List;

/**
 * Computes a pairwise text similarity matrix between two ordered text batches, pre-processing each
 * side once in {@code O(M + N)} rather than redundantly per pair.
 */
public interface TextScoreMatrix extends Family<TextScoreMatrix.Input, TextScoreMatrix.Result> {

    @Describe("Two ordered text batches for pairwise similarity matrix computation.")
    record Input(
        @Describe("Left-side texts (matrix rows).") List<String> left,
        @Describe("Right-side texts (matrix columns).") List<String> right
    ) {}
    @Describe("Pairwise similarity matrix scores[i][j] in [0.0, 1.0].")
    record Result(@Describe("2D array of pairwise similarities [left.size()][right.size()].") double[][] scores) {}

    static Class<? extends Operation<Input, Result>> fastest() {
        return LexicalScoreMatrix.class;
    }

    static Operation<Input, Result> best(Core core) {
        return new LexicalScoreMatrix(java.util.Objects.requireNonNull(core, "core"));
    }

    static Class<? extends Operation<Input, Result>> adaptive(Core core) {
        java.util.Objects.requireNonNull(core, "core");
        return LexicalScoreMatrix.class;
    }
}
