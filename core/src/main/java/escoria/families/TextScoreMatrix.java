package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.similarity.LexicalScoreMatrix;

import java.util.List;

/**
 * Computes a pairwise text similarity matrix between two ordered text batches, pre-processing each
 * side once in {@code O(M + N)} rather than redundantly per pair.
 */
public interface TextScoreMatrix extends Family<TextScoreMatrix.Input, TextScoreMatrix.Result> {

    record Input(List<String> left, List<String> right) {}
    record Result(double[][] scores) {}

    static Class<? extends Operation<Input, Result>> fastest() {
        return LexicalScoreMatrix.class;
    }

    static Operation<Input, Result> best(Core core) {
        return new LexicalScoreMatrix(core);
    }

    static Class<? extends Operation<Input, Result>> adaptive(Core core) {
        return LexicalScoreMatrix.class;
    }
}
