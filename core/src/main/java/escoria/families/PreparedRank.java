package escoria.families;

import escoria.core.Describe;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.ranking.PreparedLexicalRank;
import escoria.operations.support.OnnxTextEncoder;
import escoria.routines.ranking.PreparedHybridRankRoutine;
import escoria.routines.ranking.PreparedVectorRankRoutine;
import java.util.List;
import java.util.Objects;

/** Ranks a named prepared collection with the same match semantics as Rank. */
public interface PreparedRank extends Family<PreparedRank.Input, PreparedRank.Result> {
    @Describe("Query against a previously prepared named collection.")
    record Input(
        @Describe("Search query text.") String query,
        @Describe("Name of the prepared collection stored in computational state.") String collectionName,
        @Describe("Maximum matches to return (<= 0 returns all items).") int topK
    ) {
        public Input {
            Objects.requireNonNull(query, "query");
            Objects.requireNonNull(collectionName, "collectionName");
        }
    }
    @Describe("Ranked matches from the prepared collection ordered by descending relevance.")
    record Result(@Describe("Matched items with original index and relevance score.") List<Rank.Match> matches) {}

    static Class<? extends Operation<Input, Result>> best() {
        return OnnxTextEncoder.isConfigured() ? PreparedVectorRankRoutine.class : PreparedLexicalRank.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return OnnxTextEncoder.isConfigured() ? PreparedHybridRankRoutine.class : PreparedLexicalRank.class;
    }

    static Class<? extends Operation<Input, Result>> fastest() {
        return PreparedLexicalRank.class;
    }
}
