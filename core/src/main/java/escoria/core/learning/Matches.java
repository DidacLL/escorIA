package escoria.core.learning;

import escoria.callable.learning.Correspondences;
import escoria.callable.learning.KeyedItem;
import escoria.callable.learning.MatchedPair;
import escoria.callable.learning.MatchKeysRequest;
import escoria.callable.learning.WeightedMatch;
import escoria.callable.learning.WeightedMatchRequest;
import org.jgrapht.alg.matching.MaximumWeightBipartiteMatching;
import org.jgrapht.graph.DefaultWeightedEdge;
import org.jgrapht.graph.SimpleWeightedGraph;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Matches {
    private Matches() {}

    public static Correspondences keys(MatchKeysRequest input) {
        var leftIds = input.left().stream().map(KeyedItem::id).toList();
        var rightIds = input.right().stream().map(KeyedItem::id).toList();
        requireUniqueIds(leftIds, "left");
        requireUniqueIds(rightIds, "right");
        var leftByKey = uniqueByKey(input.left());
        var rightByKey = uniqueByKey(input.right());
        var pairs = new HashMap<String, String>();
        for (var item : input.left()) {
            String right = rightByKey.get(item.key());
            if (item.id().equals(leftByKey.get(item.key())) && right != null) {
                pairs.put(item.id(), right);
            }
        }
        return correspondences(leftIds, rightIds, pairs);
    }

    public static WeightedMatch weighted(WeightedMatchRequest input) {
        var leftIds = requireUniqueIds(input.leftIds(), "left");
        var rightIds = requireUniqueIds(input.rightIds(), "right");
        if (input.evidence().isEmpty()) {
            return new WeightedMatch(correspondences(input.leftIds(), input.rightIds(), Map.of()), 0);
        }

        var graph = new SimpleWeightedGraph<Vertex, DefaultWeightedEdge>(DefaultWeightedEdge.class);
        var left = vertices(graph, input.leftIds(), true);
        var right = vertices(graph, input.rightIds(), false);
        var weights = new HashMap<MatchedPair, Integer>();
        for (var pair : input.evidence()) {
            if (!leftIds.contains(pair.leftId()) || !rightIds.contains(pair.rightId()) || pair.weight() <= 0) {
                throw new IllegalArgumentException("Expected a positive weight between known left and right IDs: " + pair);
            }
            var key = new MatchedPair(pair.leftId(), pair.rightId());
            if (weights.putIfAbsent(key, pair.weight()) != null) {
                throw new IllegalArgumentException("Duplicate pair evidence: " + key);
            }
            var edge = graph.addEdge(new Vertex(true, pair.leftId()), new Vertex(false, pair.rightId()));
            graph.setEdgeWeight(edge, pair.weight());
        }

        var matching = new MaximumWeightBipartiteMatching<>(graph, left, right).getMatching();
        var pairs = new HashMap<String, String>();
        long total = 0;
        for (var edge : matching.getEdges()) {
            var a = graph.getEdgeSource(edge);
            var b = graph.getEdgeTarget(edge);
            if (a.left() == b.left()) throw new IllegalStateException("Matching returned a same-side edge");
            String leftId = a.left() ? a.id() : b.id();
            String rightId = a.left() ? b.id() : a.id();
            Integer weight = weights.get(new MatchedPair(leftId, rightId));
            if (weight == null || pairs.putIfAbsent(leftId, rightId) != null) {
                throw new IllegalStateException("Matching returned duplicate or unsupported pair evidence");
            }
            total = Math.addExact(total, weight);
        }
        return new WeightedMatch(correspondences(input.leftIds(), input.rightIds(), pairs), total);
    }

    private static Set<Vertex> vertices(SimpleWeightedGraph<Vertex, DefaultWeightedEdge> graph,
                                        List<String> ids, boolean left) {
        var vertices = new LinkedHashSet<Vertex>();
        for (String id : ids) {
            var vertex = new Vertex(left, id);
            graph.addVertex(vertex);
            vertices.add(vertex);
        }
        return vertices;
    }

    private static Set<String> requireUniqueIds(List<String> ids, String side) {
        var unique = new HashSet<String>();
        for (String id : ids) {
            if (id.isBlank() || !unique.add(id)) {
                throw new IllegalArgumentException("Expected nonblank and unique " + side + " ID: " + id);
            }
        }
        return unique;
    }

    private static Map<String, String> uniqueByKey(List<KeyedItem> items) {
        var unique = new HashMap<String, String>();
        for (var item : items) {
            if (item.key().isBlank()) throw new IllegalArgumentException("Expected a nonblank key for " + item.id());
            // A present null value marks a key with more than one item.
            unique.put(item.key(), unique.containsKey(item.key()) ? null : item.id());
        }
        return unique;
    }

    private static Correspondences correspondences(List<String> left, List<String> right, Map<String, String> matched) {
        var pairs = new ArrayList<MatchedPair>();
        var unmatchedLeft = new ArrayList<String>();
        var matchedRight = new HashSet<String>();
        for (String leftId : left) {
            String rightId = matched.get(leftId);
            if (rightId == null) {
                unmatchedLeft.add(leftId);
            } else {
                if (!matchedRight.add(rightId)) throw new IllegalStateException("Matching reused right ID " + rightId);
                pairs.add(new MatchedPair(leftId, rightId));
            }
        }
        var unmatchedRight = new ArrayList<String>();
        int knownMatched = 0;
        for (String rightId : right) {
            if (matchedRight.contains(rightId)) knownMatched++;
            else unmatchedRight.add(rightId);
        }
        if (knownMatched != pairs.size() || pairs.size() != matched.size()) {
            throw new IllegalStateException("Matching returned unknown IDs");
        }
        return new Correspondences(pairs, unmatchedLeft, unmatchedRight);
    }

    private record Vertex(boolean left, String id) {}
}
