package escoria.operations.matching;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.PairAssignment;
import org.jgrapht.alg.matching.MaximumWeightBipartiteMatching;
import org.jgrapht.graph.DefaultWeightedEdge;
import org.jgrapht.graph.SimpleWeightedGraph;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;

/** Solves the maximum-weight one-to-one assignment with bipartite graph matching. */
@Describe(title = "Weighted Assignment", advanced = true, value = "Finds the one-to-one pairing between two lists that achieves the highest possible total score.")
public class WeightedMatch extends Operation<PairAssignment.Input, PairAssignment.Result> implements PairAssignment {

    private record Vertex(String item, boolean left) {}

    public WeightedMatch(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        return assign(input);
    }

    /** Finds the largest total weight without assigning any item twice. */
    private static Result assign(Input input) {
        // Build a bipartite graph with separate left/right vertex partitions (items may share names across sides).
        var candidates = CandidatePairs.from(input);
        var graph = new SimpleWeightedGraph<Vertex, DefaultWeightedEdge>(DefaultWeightedEdge.class);
        var leftVertices = vertices(candidates.left(), true);
        var rightVertices = vertices(candidates.right(), false);
        leftVertices.forEach(graph::addVertex);
        rightVertices.forEach(graph::addVertex);

        // Keep the maximum weight when duplicate candidate pairs are supplied.
        for (var pair : candidates.eligible()) {
            var left = new Vertex(pair.left(), true);
            var right = new Vertex(pair.right(), false);
            var edge = graph.getEdge(left, right);
            if (edge == null) {
                edge = graph.addEdge(left, right);
                graph.setEdgeWeight(edge, pair.weight());
            } else if (pair.weight() > graph.getEdgeWeight(edge)) {
                graph.setEdgeWeight(edge, pair.weight());
            }
        }

        // Solve optimal maximum-weight one-to-one matching via JGraphT and map edges back to PairWeights.
        var matching = new MaximumWeightBipartiteMatching<>(graph, leftVertices, rightVertices).getMatching();
        var matches = new ArrayList<PairWeight>();
        for (var edge : matching.getEdges()) {
            Vertex first = graph.getEdgeSource(edge);
            Vertex second = graph.getEdgeTarget(edge);
            Vertex left = first.left() ? first : second;
            Vertex right = first.left() ? second : first;
            matches.add(new PairWeight(left.item(), right.item(), graph.getEdgeWeight(edge)));
        }
        return candidates.result(matches);
    }

    private static Set<Vertex> vertices(Collection<String> items, boolean left) {
        var vertices = new LinkedHashSet<Vertex>();
        for (var item : items) {
            vertices.add(new Vertex(item, left));
        }
        return vertices;
    }
}
