package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.ranking.LexicalTextRank;
import escoria.operations.ranking.OnnxEmbeddingRank;

import java.util.List;

/** Ranks the supplied candidates for relevance, retaining their positions in the input. */
public interface TextRank extends Family<TextRank.Input, TextRank.Result> {

    /** A nonpositive topK requests all matches the implementation found. */
    record Input(String query, List<String> candidates, int topK) {}

    /** Index is zero-based in the input list. The chosen method defines the score's scale. */
    record Match(int index, String text, double score) {}

    record Result(List<Match> matches) {}

    /** Selects the lexical method for use without a model. */
    static Class<? extends Operation<Input, Result>> fastest() {
        return LexicalTextRank.class;
    }

    /**
     * Prefers the owner-configured encoder for semantic coverage. Falls back to lexical ranking
     * when the encoder files are absent or empty. The concrete Operation checks model compatibility
     * when it runs.
     */
    static Class<? extends Operation<Input, Result>> best(Core core) {
        return OnnxEmbeddingRank.isConfigured() ? OnnxEmbeddingRank.class : LexicalTextRank.class;
    }
}
