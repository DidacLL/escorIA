package escoria.operations;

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
        var graph = new SimpleWeightedGraph<String, DefaultWeightedEdge>(DefaultWeightedEdge.class);
        var leftSet = new HashSet<String>();
        var rightSet = new HashSet<String>();

        if (input.leftItems() != null) {
            for (String l : input.leftItems()) {
                String node = "L:" + l;
                leftSet.add(node);
                graph.addVertex(node);
            }
        }
        if (input.rightItems() != null) {
            for (String r : input.rightItems()) {
                String node = "R:" + r;
                rightSet.add(node);
                graph.addVertex(node);
            }
        }
        if (input.weights() != null) {
            for (var pw : input.weights()) {
                if (!Double.isFinite(pw.weight())) {
                    throw new IllegalArgumentException("A pair weight must be finite.");
                }
                if (pw.weight() <= 0.0) {
                    continue;
                }
                String l = "L:" + pw.left();
                String r = "R:" + pw.right();
                if (leftSet.contains(l) && rightSet.contains(r)) {
                    var edge = graph.getEdge(l, r);
                    if (edge == null) {
                        edge = graph.addEdge(l, r);
                        graph.setEdgeWeight(edge, pw.weight());
                    } else if (pw.weight() > graph.getEdgeWeight(edge)) {
                        graph.setEdgeWeight(edge, pw.weight());
                    }
                }
            }
        }

        var matching = new MaximumWeightBipartiteMatching<>(graph, leftSet, rightSet).getMatching();
        var matches = new ArrayList<PairWeight>();
        var matchedLeft = new HashSet<String>();
        var matchedRight = new HashSet<String>();

        for (var edge : matching.getEdges()) {
            String s = graph.getEdgeSource(edge);
            String t = graph.getEdgeTarget(edge);
            String l = s.startsWith("L:") ? s.substring(2) : t.substring(2);
            String r = s.startsWith("R:") ? s.substring(2) : t.substring(2);
            matchedLeft.add(l);
            matchedRight.add(r);
            matches.add(new PairWeight(l, r, graph.getEdgeWeight(edge)));
        }

        var unmatchedLeft = input.leftItems() == null ? List.<String>of()
            : input.leftItems().stream().filter(x -> !matchedLeft.contains(x)).distinct().toList();
        var unmatchedRight = input.rightItems() == null ? List.<String>of()
            : input.rightItems().stream().filter(x -> !matchedRight.contains(x)).distinct().toList();

        return new Result(matching.getWeight(), List.copyOf(matches), unmatchedLeft, unmatchedRight);
    }
}
