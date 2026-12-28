package escoria.routines.clustering;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.Cluster;
import escoria.families.TextScoreMatrix;
import escoria.operations.clustering.ClusterGroups;
import escoria.operations.similarity.LexicalScoreMatrix;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** Clusters items via connected components of pairwise {@link LexicalScoreMatrix} edges above {@code similarityThreshold}. */
@Describe(title = "Similarity Cluster", category = "Organize & Compare", value = "Groups texts together whenever they share enough words to meet your similarity threshold.")
public class SimilarityGraphClusterRoutine extends Routine<Cluster.Input, Cluster.Result> implements Cluster {

    public SimilarityGraphClusterRoutine(Core core) {
        super(core);
    }

    @Override
    protected Cluster.Result execute(Cluster.Input input, Consumer<Cluster.Result> output) {
        ClusterGroups.validateInlineInput(input);
        List<String> items = input.items();
        int n = items.size();
        if (n == 0) {
            return new Cluster.Result(List.of());
        }

        // Stage 1: compute the symmetric NxN Jaccard matrix in one batch (O(N) tokenization).
        TextScoreMatrix.Result matrix = core.run(
            LexicalScoreMatrix.class,
            new TextScoreMatrix.Input(items, items)
        ).await();
        double[][] similarities = matrix.scores();

        // Stage 2: extract connected components over edges with similarity >= threshold (BFS).
        double threshold = input.similarityThreshold();
        boolean[] visited = new boolean[n];
        var components = new ArrayList<List<Integer>>();
        var queue = new ArrayDeque<Integer>();
        for (int start = 0; start < n; start++) {
            if (visited[start]) {
                continue;
            }
            var component = new ArrayList<Integer>();
            visited[start] = true;
            queue.add(start);
            while (!queue.isEmpty()) {
                int current = queue.removeFirst();
                component.add(current);
                for (int next = 0; next < n; next++) {
                    if (!visited[next] && similarities[current][next] >= threshold) {
                        visited[next] = true;
                        queue.addLast(next);
                    }
                }
            }
            Collections.sort(component);
            components.add(component);
        }

        // Stage 3: if maxClusters is set, greedily merge the two closest components (single-linkage)
        // using an incrementally updated inter-component max-similarity matrix (O(C^2) merges).
        int maxClusters = input.maxClusters();
        if (maxClusters > 0 && components.size() > maxClusters) {
            int c = components.size();
            double[][] compSim = new double[c][c];
            for (int a = 0; a < c; a++) {
                for (int b = a + 1; b < c; b++) {
                    double maxSim = maxInterComponentSimilarity(components.get(a), components.get(b), similarities);
                    compSim[a][b] = maxSim;
                    compSim[b][a] = maxSim;
                }
            }
            boolean[] active = new boolean[c];
            java.util.Arrays.fill(active, true);
            int remaining = c;
            while (remaining > maxClusters) {
                int bestA = -1;
                int bestB = -1;
                double bestSim = Double.NEGATIVE_INFINITY;
                for (int a = 0; a < c; a++) {
                    if (!active[a]) continue;
                    for (int b = a + 1; b < c; b++) {
                        if (!active[b]) continue;
                        if (compSim[a][b] > bestSim) {
                            bestSim = compSim[a][b];
                            bestA = a;
                            bestB = b;
                        }
                    }
                }
                components.get(bestA).addAll(components.get(bestB));
                Collections.sort(components.get(bestA));
                active[bestB] = false;
                remaining--;
                for (int x = 0; x < c; x++) {
                    if (active[x] && x != bestA) {
                        double mergedSim = Math.max(compSim[bestA][x], compSim[bestB][x]);
                        compSim[bestA][x] = mergedSim;
                        compSim[x][bestA] = mergedSim;
                    }
                }
            }
            var surviving = new ArrayList<List<Integer>>(remaining);
            for (int a = 0; a < c; a++) {
                if (active[a]) {
                    surviving.add(components.get(a));
                }
            }
            components = surviving;
        }

        return ClusterGroups.finalizeGroups(components);
    }

    private static double maxInterComponentSimilarity(
            List<Integer> compA, List<Integer> compB, double[][] similarities) {
        double max = Double.NEGATIVE_INFINITY;
        for (int i : compA) {
            for (int j : compB) {
                double sim = similarities[i][j];
                if (sim > max) {
                    max = sim;
                }
            }
        }
        return max;
    }
}
