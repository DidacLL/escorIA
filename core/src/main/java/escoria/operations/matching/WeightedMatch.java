package escoria.operations.matching;

import escoria.core.Core;
import escoria.core.Operation;
import org.jgrapht.alg.matching.MaximumWeightBipartiteMatching;
import org.jgrapht.graph.DefaultWeightedEdge;
import org.jgrapht.graph.SimpleWeightedGraph;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;

/**
 * Maximum-weight one-to-one bipartite assignment using JGraphT, resolving joint matches
 * where independent greedy choices would collide.
 */
public class WeightedMatch extends Operation<WeightedMatch.Input, WeightedMatch.Result> {

    public record PairWeight(String left, String right, double weight) {}

    public record Input(List<String> leftItems, List<String> rightItems, List<PairWeight> weights) {}

    public record Result(
        double totalWeight,
        List<PairWeight> matches,
        List<String> unmatchedLeft,
        List<String> unmatchedRight
    ) {}

    public WeightedMatch(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        return assign(input.leftItems(), input.rightItems(), input.weights());
    }

    /** Finds the largest total weight without assigning any item twice. Only positive edges qualify. */
    public static Result assign(List<String> leftItems, List<String> rightItems, List<PairWeight> weights) {
        var graph = new SimpleWeightedGraph<String, DefaultWeightedEdge>(DefaultWeightedEdge.class);
        var leftSet = new HashSet<String>();
        var rightSet = new HashSet<String>();

        // Qualify IDs by side so the same name can occur in both sets.
        if (leftItems != null) {
            for (String item : leftItems) {
                String vertex = "L:" + item;
                leftSet.add(vertex);
                graph.addVertex(vertex);
            }
        }
        if (rightItems != null) {
            for (String item : rightItems) {
                String vertex = "R:" + item;
                rightSet.add(vertex);
                graph.addVertex(vertex);
            }
        }
        if (weights != null) {
            for (var pair : weights) {
                if (!Double.isFinite(pair.weight())) {
                    throw new IllegalArgumentException("A pair weight must be finite.");
                }
                String left = "L:" + pair.left();
                String right = "R:" + pair.right();
                if (pair.weight() <= 0.0 || !leftSet.contains(left) || !rightSet.contains(right)) {
                    continue;
                }

                // Repeated proposals for the same pair are alternatives, each with its own weight.
                var edge = graph.getEdge(left, right);
                if (edge == null) {
                    edge = graph.addEdge(left, right);
                    graph.setEdgeWeight(edge, pair.weight());
                } else if (pair.weight() > graph.getEdgeWeight(edge)) {
                    graph.setEdgeWeight(edge, pair.weight());
                }
            }
        }

        var matching = new MaximumWeightBipartiteMatching<>(graph, leftSet, rightSet).getMatching();
        var matches = new ArrayList<PairWeight>();
        var matchedLeft = new HashSet<String>();
        var matchedRight = new HashSet<String>();

        for (var edge : matching.getEdges()) {
            String first = graph.getEdgeSource(edge);
            String second = graph.getEdgeTarget(edge);
            boolean startsOnLeft = first.startsWith("L:");
            String left = (startsOnLeft ? first : second).substring(2);
            String right = (startsOnLeft ? second : first).substring(2);
            matchedLeft.add(left);
            matchedRight.add(right);
            matches.add(new PairWeight(left, right, graph.getEdgeWeight(edge)));
        }

        var unmatchedLeft = leftItems == null ? List.<String>of()
            : leftItems.stream().filter(x -> !matchedLeft.contains(x)).distinct().toList();
        var unmatchedRight = rightItems == null ? List.<String>of()
            : rightItems.stream().filter(x -> !matchedRight.contains(x)).distinct().toList();

        return new Result(matching.getWeight(), List.copyOf(matches), unmatchedLeft, unmatchedRight);
    }
}
