package escoria.core.semantic;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.E5Role;
import escoria.callable.semantic.Score;
import escoria.callable.semantic.TextPair;

import java.util.Objects;
import java.util.Set;

/** Standalone text comparison Operations (compare.exact, compare.edit, compare.tokens, compare.e5). */
final class TextComparisons {
    private TextComparisons() {}

    static final class Exact extends Operation<TextPair, Score> {
        Exact(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected Score execute(TextPair input) {
            Objects.requireNonNull(input, "input");
            double value = input.left().equals(input.right()) ? 1.0 : 0.0;
            return new Score("unicode-exact", value);
        }
    }

    static final class Edit extends Operation<TextPair, Score> {
        Edit(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected Score execute(TextPair input) {
            Objects.requireNonNull(input, "input");
            int[] left = LexicalText.normalize(input.left()).codePoints().toArray();
            int[] right = LexicalText.normalize(input.right()).codePoints().toArray();
            if (left.length == 0 && right.length == 0) {
                return new Score("normalized-codepoint-edit", 1.0);
            }
            int distance = levenshteinDistance(left, right);
            int maxLength = Math.max(left.length, right.length);
            double similarity = 1.0 - ((double) distance / maxLength);
            return new Score("normalized-codepoint-edit", similarity);
        }

        private static int levenshteinDistance(int[] a, int[] b) {
            if (b.length > a.length) {
                int[] tmp = a;
                a = b;
                b = tmp;
            }
            int[] prev = new int[b.length + 1];
            int[] curr = new int[b.length + 1];
            for (int j = 0; j <= b.length; j++) {
                prev[j] = j;
            }
            for (int i = 1; i <= a.length; i++) {
                curr[0] = i;
                int ai = a[i - 1];
                for (int j = 1; j <= b.length; j++) {
                    int cost = ai == b[j - 1] ? 0 : 1;
                    int insert = curr[j - 1] + 1;
                    int delete = prev[j] + 1;
                    int replace = prev[j - 1] + cost;
                    curr[j] = Math.min(Math.min(insert, delete), replace);
                }
                int[] swap = prev;
                prev = curr;
                curr = swap;
            }
            return prev[b.length];
        }
    }

    static final class Tokens extends Operation<TextPair, Score> {
        Tokens(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected Score execute(TextPair input) {
            Objects.requireNonNull(input, "input");
            Set<String> left = LexicalText.distinctTokens(input.left());
            Set<String> right = LexicalText.distinctTokens(input.right());
            return new Score("lexical-set-jaccard", SemanticValidation.jaccardPair(left, right));
        }
    }

    static final class E5 extends Operation<TextPair, Score> {
        private final E5Encoder e5;

        E5(RuntimeBindings bindings, E5Encoder e5) {
            super(bindings);
            this.e5 = Objects.requireNonNull(e5, "e5");
        }

        @Override
        protected Score execute(TextPair input) {
            Objects.requireNonNull(input, "input");
            SemanticValidation.requireNonBlank(input.left(), "left");
            SemanticValidation.requireNonBlank(input.right(), "right");
            float[] left = e5.encode(input.left(), E5Role.QUERY);
            float[] right = e5.encode(input.right(), E5Role.QUERY);
            return new Score("e5-qq-cosine", SemanticValidation.dotProduct(left, right));
        }
    }
}
