package escoria.operations.clustering;

import escoria.families.Cluster;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Shared validation and canonical group-ordering helpers for clustering Operations.
 *
 * <p>Shared by {@link ExactGroup}, {@link escoria.routines.clustering.SimilarityGraphClusterRoutine}, and
 * {@link VectorKMeansCluster} so they stay decoupled from one another while enforcing the same output
 * invariant: item indices sorted ascending within each group, groups ordered by their smallest
 * item index, and {@code groupId} numbered {@code 0..groups.size()-1}.
 */
public final class ClusterGroups {

    private ClusterGroups() {}

    public static void validateInlineInput(Cluster.Input input) {
        if (input == null || input.items() == null
                || input.items().stream().anyMatch(Objects::isNull)
                || input.maxClusters() < 0
                || !Double.isFinite(input.similarityThreshold())
                || input.similarityThreshold() < 0.0
                || input.similarityThreshold() > 1.0) {
            throw new IllegalArgumentException(
                    "Cluster input requires non-null items, maxClusters >= 0, and similarityThreshold in [0.0, 1.0].");
        }
    }

    public static Cluster.Result finalizeGroups(List<List<Integer>> rawGroups) {
        var sortedGroups = new ArrayList<List<Integer>>(rawGroups.size());
        for (List<Integer> group : rawGroups) {
            var copy = new ArrayList<Integer>(group);
            Collections.sort(copy);
            sortedGroups.add(copy);
        }
        sortedGroups.sort(Comparator.comparingInt(group -> group.get(0)));

        var result = new ArrayList<Cluster.Group>(sortedGroups.size());
        for (int id = 0; id < sortedGroups.size(); id++) {
            result.add(new Cluster.Group(id, List.copyOf(sortedGroups.get(id))));
        }
        return new Cluster.Result(List.copyOf(result));
    }
}
