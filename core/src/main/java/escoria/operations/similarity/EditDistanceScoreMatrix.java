package escoria.operations.similarity;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.TextScoreMatrix;
import escoria.toolkit.TextProcessing;

import java.util.List;
import java.util.function.Consumer;

/**
 * Atomic Levenshtein similarity matrix over two text batches, pre-normalizing each item once in
 * {@code O(M + N)}.
 */
@Describe(title = "Edit-Distance Matrix", advanced = true, value = "Builds a table of spelling similarity scores between every text in two lists.")
public class EditDistanceScoreMatrix extends Operation<TextScoreMatrix.Input, TextScoreMatrix.Result>
        implements TextScoreMatrix {

    public EditDistanceScoreMatrix(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.left() == null || input.right() == null) {
            throw new IllegalArgumentException("Left and right text lists are required.");
        }
        List<String> left = input.left();
        List<String> right = input.right();
        int m = left.size();
        int n = right.size();
        double[][] scores = new double[m][n];
        if (m == 0 || n == 0) {
            return new Result(scores);
        }

        // Pre-normalize all left items once (O(M)) before computing pairwise edit distances.
        String[] leftNorm = new String[m];
        for (int i = 0; i < m; i++) {
            leftNorm[i] = SimilarityText.normalize(left.get(i));
        }

        // Symmetric self-comparison: compute only the upper triangle and mirror across the diagonal.
        if (left == right || left.equals(right)) {
            for (int i = 0; i < m; i++) {
                scores[i][i] = 1.0;
                String a = leftNorm[i];
                for (int j = i + 1; j < m; j++) {
                    double score = editSimilarity(a, leftNorm[j]);
                    scores[i][j] = score;
                    scores[j][i] = score;
                }
            }
            return new Result(scores);
        }

        String[] rightNorm = new String[n];
        for (int j = 0; j < n; j++) {
            rightNorm[j] = SimilarityText.normalize(right.get(j));
        }

        for (int i = 0; i < m; i++) {
            String a = leftNorm[i];
            double[] row = scores[i];
            for (int j = 0; j < n; j++) {
                row[j] = editSimilarity(a, rightNorm[j]);
            }
        }
        return new Result(scores);
    }

    private static double editSimilarity(String left, String right) {
        if (left.equals(right)) {
            return 1.0;
        }
        int length = Math.max(left.length(), right.length());
        // Pass the shorter string second so the two-row DP allocates only O(min(|left|, |right|)).
        int distance = left.length() >= right.length()
            ? TextProcessing.levenshtein(left, right)
            : TextProcessing.levenshtein(right, left);
        return 1.0 - (double) distance / length;
    }
}
