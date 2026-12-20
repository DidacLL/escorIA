package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.clustering.ExactGroup;
import escoria.routines.SimilarityGraphClusterRoutine;

import java.util.List;

/**
 * Unsupervised grouping of inline text items.
 * Group indices are sorted ascending, groups are ordered by smallest itemIndex,
 * and groupId runs 0..groups.size()-1.
 */
public interface Cluster extends Family<Cluster.Input, Cluster.Result> {

    record Input(List<String> items, int maxClusters, double similarityThreshold) {}

    record Group(int groupId, List<Integer> itemIndices) {}

    record Result(List<Group> groups) {}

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
