package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.LexicalTextRank;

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
}
