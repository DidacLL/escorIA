package escoria.operations.clustering;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.Cluster;
import escoria.families.TextSimilarity;
import escoria.operations.similarity.LexicalSimilarity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** Clusters items via connected components of pairwise LexicalSimilarity edges above similarityThreshold. */
public class SimilarityGraphCluster extends Operation<Cluster.Input, Cluster.Result> implements Cluster {

    public SimilarityGraphCluster(Core core) {
        super(core);
    }

    @Override
    public Cluster.Result execute(Cluster.Input input, Consumer<Cluster.Result> output) {
        ClusterGroups.validateInlineInput(input);
        List<String> items = input.items();
        int n = items.size();
        if (n == 0) {
            return new Cluster.Result(List.of());
        }

        double[][] similarities = new double[n][n];
        var lexicalSimilarity = new LexicalSimilarity(core);
        for (int i = 0; i < n; i++) {
            similarities[i][i] = 1.0;
            for (int j = i + 1; j < n; j++) {
                double score = lexicalSimilarity.execute(
                        new TextSimilarity.Input(items.get(i), items.get(j)), ignored -> {}).score();
                similarities[i][j] = score;
                similarities[j][i] = score;
            }
        }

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

        int maxClusters = input.maxClusters();
        if (maxClusters > 0) {
            while (components.size() > maxClusters) {
                int bestA = 0;
                int bestB = 1;
                double bestSim = Double.NEGATIVE_INFINITY;
                for (int a = 0; a < components.size(); a++) {
                    List<Integer> compA = components.get(a);
                    for (int b = a + 1; b < components.size(); b++) {
                        List<Integer> compB = components.get(b);
                        double maxInterSim = maxInterComponentSimilarity(compA, compB, similarities);
                        if (maxInterSim > bestSim) {
                            bestSim = maxInterSim;
                            bestA = a;
                            bestB = b;
                        }
                    }
                }
                List<Integer> merged = components.get(bestA);
                merged.addAll(components.remove(bestB));
                Collections.sort(merged);
            }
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
