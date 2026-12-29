package escoria.operations.similarity;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.TextScoreMatrix;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Atomic Jaccard token-set similarity matrix over two text batches, pre-normalizing and
 * pre-tokenizing each item once in {@code O(M + N)}.
 */
@Describe(title = "Lexical Score Matrix", advanced = true, value = "Builds a table of shared-word similarity scores between every text in two lists.")
public class LexicalScoreMatrix extends Operation<TextScoreMatrix.Input, TextScoreMatrix.Result>
        implements TextScoreMatrix {

    public LexicalScoreMatrix(Core core) {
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

        // Pre-normalize and pre-tokenize the left batch once (O(M)) instead of per pair.
        String[] leftNorm = new String[m];
        List<Set<String>> leftTokens = new ArrayList<>(m);
        for (int i = 0; i < m; i++) {
            String normalized = SimilarityText.normalize(left.get(i));
            leftNorm[i] = normalized;
            leftTokens.add(new HashSet<>(TextProcessing.tokenize(normalized)));
        }

        // Symmetric self-comparison: skip right tokenization and compute only the upper triangle.
        if (left == right || left.equals(right)) {
            for (int i = 0; i < m; i++) {
                scores[i][i] = 1.0;
                String aNorm = leftNorm[i];
                Set<String> aTokens = leftTokens.get(i);
                for (int j = i + 1; j < m; j++) {
                    double score = jaccard(aNorm, aTokens, leftNorm[j], leftTokens.get(j));
                    scores[i][j] = score;
                    scores[j][i] = score;
                }
            }
            return new Result(scores);
        }

        String[] rightNorm = new String[n];
        List<Set<String>> rightTokens = new ArrayList<>(n);
        for (int j = 0; j < n; j++) {
            String normalized = SimilarityText.normalize(right.get(j));
            rightNorm[j] = normalized;
            rightTokens.add(new HashSet<>(TextProcessing.tokenize(normalized)));
        }

        for (int i = 0; i < m; i++) {
            String aNorm = leftNorm[i];
            Set<String> aTokens = leftTokens.get(i);
            double[] row = scores[i];
            for (int j = 0; j < n; j++) {
                row[j] = jaccard(aNorm, aTokens, rightNorm[j], rightTokens.get(j));
            }
        }
        return new Result(scores);
    }

    private static double jaccard(String aNorm, Set<String> a, String bNorm, Set<String> b) {
        if (aNorm.equals(bNorm)) {
            return 1.0;
        }
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        // Iterate over the smaller token set to minimize hash lookups.
        Set<String> smaller = a.size() <= b.size() ? a : b;
        Set<String> larger = smaller == a ? b : a;
        int intersection = 0;
        for (String token : smaller) {
            if (larger.contains(token)) {
                intersection++;
            }
        }
        return (double) intersection / ((long) a.size() + b.size() - intersection);
    }
}
