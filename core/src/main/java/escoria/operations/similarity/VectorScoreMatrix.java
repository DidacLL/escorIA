package escoria.operations.similarity;

import escoria.core.Core;
import escoria.core.Operation;

import java.util.function.Consumer;

/**
 * Atomic dense vector cosine similarity matrix Operation over two batches of equal-dimension
 * finite vectors. Returns {@code 0.0} when either vector has zero magnitude.
 */
public class VectorScoreMatrix extends Operation<VectorScoreMatrix.Input, VectorScoreMatrix.Result> {

    public record Input(float[][] left, float[][] right) {}
    public record Result(double[][] scores) {}

    public VectorScoreMatrix(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.left() == null || input.right() == null) {
            throw new IllegalArgumentException("Left and right vector batches are required.");
        }
        float[][] left = input.left();
        float[][] right = input.right();
        if (left.length == 0 || right.length == 0) {
            return new Result(new double[left.length][right.length]);
        }
        // Validate finite components and uniform dimensions across both batches up front.
        int dims = validateBatch(left, -1, "left");
        validateBatch(right, dims, "right");

        double[][] scores = new double[left.length][right.length];
        if (left == right) {
            // Symmetric self-matrix: compute only the upper triangle and mirror to the lower half.
            for (int i = 0; i < left.length; i++) {
                scores[i][i] = isZero(left[i]) ? 0.0 : 1.0;
                for (int j = i + 1; j < left.length; j++) {
                    double score = cosine(left[i], left[j]);
                    scores[i][j] = score;
                    scores[j][i] = score;
                }
            }
        } else {
            for (int i = 0; i < left.length; i++) {
                float[] l = left[i];
                double[] row = scores[i];
                for (int j = 0; j < right.length; j++) {
                    row[j] = cosine(l, right[j]);
                }
            }
        }
        return new Result(scores);
    }

    private static int validateBatch(float[][] batch, int expectedDims, String side) {
        int dims = expectedDims;
        for (int i = 0; i < batch.length; i++) {
            float[] vec = batch[i];
            if (vec == null || vec.length == 0) {
                throw new IllegalArgumentException("Nonempty vector required on " + side + " at index " + i);
            }
            if (dims < 0) {
                dims = vec.length;
            } else if (vec.length != dims) {
                throw new IllegalArgumentException("Vector dimensions must match across batches.");
            }
            for (float v : vec) {
                if (!Float.isFinite(v)) {
                    throw new IllegalArgumentException("Nonfinite vector component on " + side + " at index " + i);
                }
            }
        }
        return dims;
    }

    private static boolean isZero(float[] vec) {
        for (float v : vec) {
            if (v != 0.0f) {
                return false;
            }
        }
        return true;
    }

    /** Scale-normalized cosine similarity avoiding float overflow/underflow; returns 0.0 for zero vectors. */
    private static double cosine(float[] left, float[] right) {
        double leftScale = 0.0;
        double rightScale = 0.0;
        for (int i = 0; i < left.length; i++) {
            leftScale = Math.max(leftScale, Math.abs((double) left[i]));
            rightScale = Math.max(rightScale, Math.abs((double) right[i]));
        }
        if (leftScale == 0.0 || rightScale == 0.0) {
            return 0.0;
        }
        double dot = 0.0;
        double leftNormSq = 0.0;
        double rightNormSq = 0.0;
        for (int i = 0; i < left.length; i++) {
            double a = left[i] / leftScale;
            double b = right[i] / rightScale;
            dot += a * b;
            leftNormSq += a * a;
            rightNormSq += b * b;
        }
        double cos = dot / Math.sqrt(leftNormSq * rightNormSq);
        return Math.max(-1.0, Math.min(1.0, cos));
    }
}
