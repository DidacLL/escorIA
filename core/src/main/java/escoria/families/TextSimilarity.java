package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.similarity.ExactNormalizedSimilarity;
import escoria.operations.similarity.LexicalSimilarity;
import escoria.operations.support.OnnxTextEncoder;
import escoria.routines.EmbeddingTextSimilarityRoutine;

/**
 * Compares two plain texts. Scores are finite and between 0 and 1, inclusive;
 * higher means more similar according to the selected technique, not a probability.
 * Null text is treated as empty. Deterministic strategies ignore case, diacritics
 * and differences in whitespace runs.
 */
public interface TextSimilarity extends Family<TextSimilarity.Input, TextSimilarity.Result> {

    record Input(String left, String right) {}
    record Result(double score) {}

    /** Selects semantic embedding comparison when configured, falling back to lexical similarity. */
    static Class<? extends Operation<Input, Result>> best() {
        return OnnxTextEncoder.isConfigured() ? EmbeddingTextSimilarityRoutine.class : LexicalSimilarity.class;
    }

    /** Selects lexical similarity when unconfigured, or semantic embedding comparison when configured. */
    static Class<? extends Operation<Input, Result>> adaptive() {
        return OnnxTextEncoder.isConfigured() ? EmbeddingTextSimilarityRoutine.class : LexicalSimilarity.class;
    }

    /** Selects normalized equality without edit-distance or token-set computation. */
    static Class<? extends Operation<Input, Result>> fastest() {
        return ExactNormalizedSimilarity.class;
    }
}
