package escoria.families;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.ranking.LexicalRank;
import escoria.operations.support.OnnxTextEncoder;
import escoria.routines.ranking.HybridRankRoutine;
import java.util.List;

/** Ranks inline text candidates by relevance to a query. Scores are method-specific,
 * finite, and higher means more relevant; they are not probabilities.
 * Ties retain input order. Nonpositive topK requests all candidates.
 */
public interface Rank extends Family<Rank.Input, Rank.Result> {
    @Describe("Query and inline candidate texts to rank by relevance.")
    record Input(
        @Describe("Search query text.") String query,
        @Describe("Ordered list of candidate texts to score.") List<String> candidates,
        @Describe("Maximum matches to return (<= 0 returns all candidates).") int topK
    ) {
        public Input {
            java.util.Objects.requireNonNull(query, "query");
            candidates = List.copyOf(candidates);
        }
    }
    /** Zero-based original candidate position; duplicate texts remain distinct. */
    record Match(int index, String text, double score) {}
    @Describe("Ranked candidate matches ordered from highest to lowest relevance.")
    record Result(@Describe("Matched candidates with original index and relevance score.") List<Match> matches) {}

    static Class<? extends Operation<Input, Result>> best() {
        return OnnxTextEncoder.isConfigured() ? HybridRankRoutine.class : LexicalRank.class;
    }

    /** Selects the best configured implementation for this Core's application root. */
    static Class<? extends Operation<Input, Result>> best(Core core) {
        return OnnxTextEncoder.isConfigured(java.util.Objects.requireNonNull(core, "core").getRoot())
            ? HybridRankRoutine.class : LexicalRank.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return OnnxTextEncoder.isConfigured() && Runtime.getRuntime().availableProcessors() >= 2
            ? HybridRankRoutine.class : LexicalRank.class;
    }

    /** Chooses between hybrid and lexical ranking using the current Core resource observations. */
    static Class<? extends Operation<Input, Result>> adaptive(Core core) {
        return OnnxTextEncoder.isAdaptiveCandidate(core, 2) ? HybridRankRoutine.class : LexicalRank.class;
    }

    static Class<? extends Operation<Input, Result>> fastest() {
        return LexicalRank.class;
    }
}
