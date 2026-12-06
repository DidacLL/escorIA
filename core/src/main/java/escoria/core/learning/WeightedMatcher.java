package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.Correspondences;
import escoria.callable.learning.MatchedPair;
import escoria.callable.learning.PairEvidence;
import escoria.callable.learning.WeightedMatch;
import escoria.callable.learning.WeightedMatchRequest;
import org.jgrapht.alg.matching.MaximumWeightBipartiteMatching;
import org.jgrapht.graph.DefaultWeightedEdge;
import org.jgrapht.graph.SimpleWeightedGraph;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class WeightedMatcher extends Operation<WeightedMatchRequest, WeightedMatch> {
    private enum Side {
        LEFT,
        RIGHT
    }

    private record Vertex(Side side, int index, String id) {}

    private record EdgeKey(int leftIndex, int rightIndex) {}

    WeightedMatcher(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected WeightedMatch execute(WeightedMatchRequest input) {
        if (input == null) {
            throw new IllegalArgumentException("WeightedMatchRequest must not be null");
        }
        Map<String, Integer> leftIndex = indexIds(input.leftIds(), "left");
        Map<String, Integer> rightIndex = indexIds(input.rightIds(), "right");

        Map<EdgeKey, Integer> edgeWeights = new LinkedHashMap<>();
        for (PairEvidence edge : input.evidence()) {
            if (edge == null) {
                throw new IllegalArgumentException("PairEvidence must not be null");
            }
            Integer li = leftIndex.get(edge.leftId());
            if (li == null) {
                throw new IllegalArgumentException("Unknown leftId in evidence: " + edge.leftId());
            }
            Integer ri = rightIndex.get(edge.rightId());
            if (ri == null) {
                throw new IllegalArgumentException("Unknown rightId in evidence: " + edge.rightId());
            }
            if (edge.weight() <= 0) {
                throw new IllegalArgumentException(
                        "Evidence weight must be positive for (" + edge.leftId() + ", " + edge.rightId() + "): "
                                + edge.weight());
            }
            EdgeKey key = new EdgeKey(li, ri);
            if (edgeWeights.putIfAbsent(key, edge.weight()) != null) {
                throw new IllegalArgumentException(
                        "Duplicate evidence for pair (" + edge.leftId() + ", " + edge.rightId() + ")");
            }
        }

        if (input.leftIds().isEmpty() || input.rightIds().isEmpty() || edgeWeights.isEmpty()) {
            return new WeightedMatch(
                    new Correspondences(List.of(), input.leftIds(), input.rightIds()),
                    0L);
        }

        SimpleWeightedGraph<Vertex, DefaultWeightedEdge> graph =
                new SimpleWeightedGraph<>(DefaultWeightedEdge.class);
        List<Vertex> leftVertices = new ArrayList<>(input.leftIds().size());
        Set<Vertex> leftPartition = new LinkedHashSet<>(input.leftIds().size());
        for (int i = 0; i < input.leftIds().size(); i++) {
            Vertex vertex = new Vertex(Side.LEFT, i, input.leftIds().get(i));
            leftVertices.add(vertex);
            leftPartition.add(vertex);
            graph.addVertex(vertex);
        }

        List<Vertex> rightVertices = new ArrayList<>(input.rightIds().size());
        Set<Vertex> rightPartition = new LinkedHashSet<>(input.rightIds().size());
        for (int j = 0; j < input.rightIds().size(); j++) {
            Vertex vertex = new Vertex(Side.RIGHT, j, input.rightIds().get(j));
            rightVertices.add(vertex);
            rightPartition.add(vertex);
            graph.addVertex(vertex);
        }

        for (Map.Entry<EdgeKey, Integer> entry : edgeWeights.entrySet()) {
            EdgeKey key = entry.getKey();
            DefaultWeightedEdge edge = graph.addEdge(
                    leftVertices.get(key.leftIndex()),
                    rightVertices.get(key.rightIndex()));
            graph.setEdgeWeight(edge, (double) entry.getValue());
        }

        var matching = new MaximumWeightBipartiteMatching<>(graph, leftPartition, rightPartition)
                .getMatching();

        Set<Integer> usedLeft = new HashSet<>();
        Set<Integer> usedRight = new HashSet<>();
        List<EdgeKey> matchedKeys = new ArrayList<>();
        long totalWeight = 0L;

        for (DefaultWeightedEdge edge : matching.getEdges()) {
            Vertex source = graph.getEdgeSource(edge);
            Vertex target = graph.getEdgeTarget(edge);
            Vertex leftVertex;
            Vertex rightVertex;
            if (source.side() == Side.LEFT && target.side() == Side.RIGHT) {
                leftVertex = source;
                rightVertex = target;
            } else if (source.side() == Side.RIGHT && target.side() == Side.LEFT) {
                leftVertex = target;
                rightVertex = source;
            } else {
                throw new IllegalStateException("Matched edge does not connect left and right partitions");
            }
            if (!leftPartition.contains(leftVertex) || !rightPartition.contains(rightVertex)) {
                throw new IllegalStateException("Matched vertex outside input partitions");
            }
            if (!usedLeft.add(leftVertex.index())) {
                throw new IllegalStateException("Left vertex matched more than once: " + leftVertex.id());
            }
            if (!usedRight.add(rightVertex.index())) {
                throw new IllegalStateException("Right vertex matched more than once: " + rightVertex.id());
            }
            EdgeKey key = new EdgeKey(leftVertex.index(), rightVertex.index());
            Integer originalWeight = edgeWeights.get(key);
            if (originalWeight == null) {
                throw new IllegalStateException(
                        "Matched edge missing from input evidence: (" + leftVertex.id() + ", " + rightVertex.id() + ")");
            }
            totalWeight = Math.addExact(totalWeight, (long) originalWeight);
            matchedKeys.add(key);
        }

        matchedKeys.sort(Comparator.comparingInt(EdgeKey::leftIndex));
        List<MatchedPair> pairs = new ArrayList<>(matchedKeys.size());
        for (EdgeKey key : matchedKeys) {
            pairs.add(new MatchedPair(
                    input.leftIds().get(key.leftIndex()),
                    input.rightIds().get(key.rightIndex())));
        }

        List<String> unmatchedLeft = new ArrayList<>();
        for (int i = 0; i < input.leftIds().size(); i++) {
            if (!usedLeft.contains(i)) {
                unmatchedLeft.add(input.leftIds().get(i));
            }
        }

        List<String> unmatchedRight = new ArrayList<>();
        for (int j = 0; j < input.rightIds().size(); j++) {
            if (!usedRight.contains(j)) {
                unmatchedRight.add(input.rightIds().get(j));
            }
        }

        return new WeightedMatch(
                new Correspondences(pairs, unmatchedLeft, unmatchedRight),
                totalWeight);
    }

    private static Map<String, Integer> indexIds(List<String> ids, String side) {
        Map<String, Integer> indexById = new HashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("ID on " + side + " must not be blank");
            }
            if (indexById.putIfAbsent(id, i) != null) {
                throw new IllegalArgumentException("Duplicate ID on " + side + ": " + id);
            }
        }
        return indexById;
    }
}
