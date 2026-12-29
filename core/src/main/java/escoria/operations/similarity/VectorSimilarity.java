package escoria.operations.similarity;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;

import java.util.function.Consumer;

/**
 * Cosine similarity for a pair of finite, equally sized dense vectors.
 * Returns 0.0 when either vector has zero magnitude. For nonzero vectors
 * the score is in [-1.0, 1.0]; negative values represent opposed directions.
 */
@Describe(title = "Vector Similarity", advanced = true, value = "Measures how closely two numeric meaning vectors align.")
public class VectorSimilarity extends Operation<VectorSimilarity.Input, VectorSimilarity.Result> {

    public record Input(float[] left, float[] right) {}
    public record Result(double score) {}

    public VectorSimilarity(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.left() == null || input.right() == null) {
            throw new IllegalArgumentException("Two vectors are required.");
        }
        float[] left = input.left();
        float[] right = input.right();
        if (left.length != right.length || left.length == 0) {
            throw new IllegalArgumentException("Vectors must have equal, nonzero dimensions.");
        }

        // Normalize each component while accumulating to avoid overflow of squared
        // float values and underflow of tiny vector magnitudes in double arithmetic.
        double leftScale = 0.0;
        double rightScale = 0.0;
        for (int i = 0; i < left.length; i++) {
            if (!Float.isFinite(left[i]) || !Float.isFinite(right[i])) {
                throw new IllegalArgumentException("Vector components must be finite.");
            }
            leftScale = Math.max(leftScale, Math.abs((double) left[i]));
            rightScale = Math.max(rightScale, Math.abs((double) right[i]));
        }
        if (leftScale == 0.0 || rightScale == 0.0) {
            return new Result(0.0);
        }

        double dot = 0.0;
        double leftNormSquared = 0.0;
        double rightNormSquared = 0.0;
        for (int i = 0; i < left.length; i++) {
            double a = left[i] / leftScale;
            double b = right[i] / rightScale;
            dot += a * b;
            leftNormSquared += a * a;
            rightNormSquared += b * b;
        }
        double cosine = dot / Math.sqrt(leftNormSquared * rightNormSquared);
        // Rounding can overshoot the theoretical interval by a few ULPs.
        return new Result(Math.max(-1.0, Math.min(1.0, cosine)));
    }
}
