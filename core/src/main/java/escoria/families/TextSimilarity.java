package escoria.families;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.similarity.ExactNormalizedSimilarity;
import escoria.operations.similarity.LexicalSimilarity;
import escoria.operations.support.OnnxTextEncoder;
import escoria.routines.similarity.EmbeddingTextSimilarityRoutine;

/**
 * Compares two plain texts. Scores are finite and between 0 and 1, inclusive;
 * higher means more similar according to the selected technique, not a probability.
 * Null text is treated as empty. Deterministic strategies ignore case, diacritics
 * and differences in whitespace runs.
 */
public interface TextSimilarity extends Family<TextSimilarity.Input, TextSimilarity.Result> {

    @Describe("Two plain texts to compare for similarity.")
    record Input(
        @Describe("First text to compare.") String left,
        @Describe("Second text to compare.") String right
    ) {}
    @Describe("Similarity score in [0.0, 1.0] (higher means more similar).")
    record Result(@Describe("Normalized similarity score in [0.0, 1.0].") double score) {}

    /** Selects semantic embedding comparison when configured, falling back to lexical similarity. */
    static Class<? extends Operation<Input, Result>> best() {
        return OnnxTextEncoder.isConfigured() ? EmbeddingTextSimilarityRoutine.class : LexicalSimilarity.class;
    }

    /** Selects the best configured implementation for this Core's application root. */
    static Class<? extends Operation<Input, Result>> best(Core core) {
        return OnnxTextEncoder.isConfigured(java.util.Objects.requireNonNull(core, "core").getRoot())
            ? EmbeddingTextSimilarityRoutine.class : LexicalSimilarity.class;
    }

    /** Selects semantic embedding comparison when configured, falling back to lexical similarity. */
    static Class<? extends Operation<Input, Result>> adaptive() {
        return OnnxTextEncoder.isConfigured() ? EmbeddingTextSimilarityRoutine.class : LexicalSimilarity.class;
    }

    /** Chooses between embedding and lexical similarity using the current Core resource observations. */
    static Class<? extends Operation<Input, Result>> adaptive(Core core) {
        return OnnxTextEncoder.isAdaptiveCandidate(core, 1)
            ? EmbeddingTextSimilarityRoutine.class : LexicalSimilarity.class;
    }

    /** Selects normalized equality without edit-distance or token-set computation. */
    static Class<? extends Operation<Input, Result>> fastest() {
        return ExactNormalizedSimilarity.class;
    }
}
