package escoria.families;

import escoria.core.Describe;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.clustering.ExactGroup;
import escoria.routines.clustering.SimilarityGraphClusterRoutine;

import java.util.List;

/**
 * Unsupervised grouping of inline text items.
 * Group indices are sorted ascending, groups are ordered by smallest itemIndex,
 * and groupId runs 0..groups.size()-1.
 */
public interface Cluster extends Family<Cluster.Input, Cluster.Result> {

    @Describe("Items to group along with optional cluster cap and similarity threshold.")
    record Input(
        @Describe("Ordered list of texts to cluster.") List<String> items,
        @Describe("Maximum number of clusters (0 = no cap).") int maxClusters,
        @Describe("Minimum pairwise similarity in [0.0, 1.0] to link two items.") double similarityThreshold
    ) {}

    record Group(int groupId, List<Integer> itemIndices) {}

    @Describe("Canonically ordered clusters containing zero-based item indices.")
    record Result(@Describe("Groups ordered by smallest item index.") List<Group> groups) {}

    static Class<? extends Operation<Input, Result>> fastest() {
        return ExactGroup.class;
    }

    static Class<? extends Operation<Input, Result>> best() {
        return SimilarityGraphClusterRoutine.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return SimilarityGraphClusterRoutine.class;
    }
}
