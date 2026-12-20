package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.ranking.PreparedLexicalRank;
import escoria.operations.support.OnnxTextEncoder;
import escoria.routines.PreparedHybridRankRoutine;
import escoria.routines.PreparedVectorRankRoutine;
import java.util.List;
import java.util.Objects;

/** Ranks a named prepared collection with the same match semantics as Rank. */
public interface PreparedRank extends Family<PreparedRank.Input, PreparedRank.Result> {
    record Input(String query, String collectionName, int topK) {
        public Input {
            Objects.requireNonNull(query, "query");
            Objects.requireNonNull(collectionName, "collectionName");
        }
    }
    record Result(List<Rank.Match> matches) {}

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
