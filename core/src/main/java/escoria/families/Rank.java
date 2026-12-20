package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.ranking.LexicalRank;
import escoria.operations.support.OnnxTextEncoder;
import escoria.routines.HybridRankRoutine;
import java.util.List;

/** Ranks inline text candidates by relevance to a query. Scores are method-specific,
 * finite, and higher means more relevant; they are not probabilities.
 * Ties retain input order. Nonpositive topK requests all candidates.
 */
public interface Rank extends Family<Rank.Input, Rank.Result> {
    record Input(String query, List<String> candidates, int topK) {
        public Input {
            java.util.Objects.requireNonNull(query, "query");
            candidates = List.copyOf(candidates);
        }
    }
    /** Zero-based original candidate position; duplicate texts remain distinct. */
    record Match(int index, String text, double score) {}
    record Result(List<Match> matches) {}

    static Class<? extends Operation<Input, Result>> best() {
        return OnnxTextEncoder.isConfigured() ? HybridRankRoutine.class : LexicalRank.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return OnnxTextEncoder.isConfigured() && Runtime.getRuntime().availableProcessors() >= 2
            ? HybridRankRoutine.class : LexicalRank.class;
    }

    static Class<? extends Operation<Input, Result>> fastest() {
        return LexicalRank.class;
    }
}
