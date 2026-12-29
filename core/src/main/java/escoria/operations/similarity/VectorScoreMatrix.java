package escoria.operations.similarity;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;

import java.util.function.Consumer;

/**
 * Atomic dense vector cosine similarity matrix Operation over two batches of equal-dimension
 * finite vectors. Pre-normalizes each vector once in {@code O((M + N) * D)} so the pairwise
 * {@code O(M * N * D)} loop is a division-free dot product. Returns {@code 0.0} when either
 * vector has zero magnitude.
 */
@Describe(title = "Vector Score Matrix", advanced = true, value = "Builds a table of similarity scores between two batches of numeric meaning vectors.")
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

        // Validate dimensions and pre-normalize each side once in O((M + N) * D).
        int dims = validateAndGetDimensions(left, -1, "left");
        double[][] leftUnit = normalizeBatch(left, dims);

        double[][] scores = new double[left.length][right.length];
        if (left == right) {
            // Symmetric self-matrix: compute only the upper triangle and mirror to the lower half.
            for (int i = 0; i < left.length; i++) {
                double[] a = leftUnit[i];
                if (a == null) {
                    continue;
                }
                scores[i][i] = 1.0;
                for (int j = i + 1; j < left.length; j++) {
                    double[] b = leftUnit[j];
                    if (b == null) {
                        continue;
                    }
                    double score = clampedDot(a, b);
                    scores[i][j] = score;
                    scores[j][i] = score;
                }
            }
        } else {
            validateAndGetDimensions(right, dims, "right");
            double[][] rightUnit = normalizeBatch(right, dims);
            for (int i = 0; i < left.length; i++) {
                double[] a = leftUnit[i];
                if (a == null) {
                    continue;
                }
                double[] row = scores[i];
                for (int j = 0; j < right.length; j++) {
                    double[] b = rightUnit[j];
                    if (b != null) {
                        row[j] = clampedDot(a, b);
                    }
                }
            }
        }
        return new Result(scores);
    }

    private static int validateAndGetDimensions(float[][] batch, int expectedDims, String side) {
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

    /** Scale-normalizes each vector to unit length in double precision; zero vectors map to {@code null}. */
    private static double[][] normalizeBatch(float[][] batch, int dims) {
        double[][] unit = new double[batch.length][];
        for (int i = 0; i < batch.length; i++) {
            float[] vec = batch[i];
            double scale = 0.0;
            for (int d = 0; d < dims; d++) {
                double abs = Math.abs((double) vec[d]);
                if (abs > scale) {
                    scale = abs;
                }
            }
            if (scale == 0.0) {
                continue;
            }
            double[] normalized = new double[dims];
            double normSq = 0.0;
            for (int d = 0; d < dims; d++) {
                double v = vec[d] / scale;
                normalized[d] = v;
                normSq += v * v;
            }
            double invNorm = 1.0 / Math.sqrt(normSq);
            for (int d = 0; d < dims; d++) {
                normalized[d] *= invNorm;
            }
            unit[i] = normalized;
        }
        return unit;
    }

    private static double clampedDot(double[] left, double[] right) {
        double dot = 0.0;
        for (int d = 0; d < left.length; d++) {
            dot += left[d] * right[d];
        }
        return Math.max(-1.0, Math.min(1.0, dot));
    }
}
