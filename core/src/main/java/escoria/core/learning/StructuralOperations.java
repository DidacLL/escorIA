package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.*;
import org.jgrapht.alg.matching.MaximumWeightBipartiteMatching;
import org.jgrapht.graph.DefaultWeightedEdge;
import org.jgrapht.graph.SimpleWeightedGraph;

import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

public final class StructuralOperations {
    private StructuralOperations() {}

    private static void uniqueIds(List<String> ids) {
        var seen = new HashSet<String>();
        for (String id : ids) {
            if (id.isBlank() || !seen.add(id)) throw new IllegalArgumentException("Invalid or duplicate ID: " + id);
        }
    }

    private static Correspondences correspondences(List<String> left, List<String> right, Map<String, String> matches) {
        var used = Set.copyOf(matches.values());
        if (used.size() != matches.size()) throw new IllegalStateException("A right item was matched more than once");
        var pairs = left.stream().filter(matches::containsKey).map(id -> new MatchedPair(id, matches.get(id))).toList();
        if (pairs.size() != matches.size() || !new HashSet<>(right).containsAll(used)) {
            throw new IllegalStateException("A matched item was outside the supplied collections");
        }
        return new Correspondences(pairs, left.stream().filter(id -> !matches.containsKey(id)).toList(),
                right.stream().filter(id -> !used.contains(id)).toList());
    }

    public static final class MatchKeys extends Operation<MatchKeysRequest, Correspondences> {
        public MatchKeys(RuntimeBindings bindings) { super(bindings); }

        @Override
        protected Correspondences execute(MatchKeysRequest input) {
            var left = input.left().stream().map(KeyedItem::id).toList();
            var right = input.right().stream().map(KeyedItem::id).toList();
            uniqueIds(left);
            uniqueIds(right);
            var leftKeys = byUniqueKey(input.left());
            var rightKeys = byUniqueKey(input.right());
            var matches = new HashMap<String, String>();
            leftKeys.forEach((key, id) -> {
                if (rightKeys.containsKey(key)) matches.put(id, rightKeys.get(key));
            });
            return correspondences(left, right, matches);
        }

        private Map<String, String> byUniqueKey(List<KeyedItem> entries) {
            var byKey = new HashMap<String, String>();
            var repeated = new HashSet<String>();
            for (var item : entries) {
                if (item.key().isBlank()) throw new IllegalArgumentException("Match keys must be nonblank");
                if (byKey.putIfAbsent(item.key(), item.id()) != null) repeated.add(item.key());
            }
            repeated.forEach(byKey::remove);
            return byKey;
        }
    }

    private record Vertex(boolean left, String id) {}

    public static final class MatchWeighted extends Operation<WeightedMatchRequest, WeightedMatch> {
        public MatchWeighted(RuntimeBindings bindings) { super(bindings); }

        @Override
        protected WeightedMatch execute(WeightedMatchRequest input) {
            uniqueIds(input.leftIds());
            uniqueIds(input.rightIds());
            var graph = new SimpleWeightedGraph<Vertex, DefaultWeightedEdge>(DefaultWeightedEdge.class);
            var left = new LinkedHashSet<Vertex>();
            var right = new LinkedHashSet<Vertex>();
            input.leftIds().forEach(id -> left.add(new Vertex(true, id)));
            input.rightIds().forEach(id -> right.add(new Vertex(false, id)));
            left.forEach(graph::addVertex);
            right.forEach(graph::addVertex);
            var evidence = new HashMap<DefaultWeightedEdge, PairEvidence>();
            for (var pair : input.evidence()) {
                var a = new Vertex(true, pair.leftId());
                var b = new Vertex(false, pair.rightId());
                if (pair.weight() <= 0 || !left.contains(a) || !right.contains(b)) {
                    throw new IllegalArgumentException("Invalid pair evidence: " + pair);
                }
                var edge = graph.addEdge(a, b);
                if (edge == null) throw new IllegalArgumentException("Duplicate pair evidence: " + pair);
                graph.setEdgeWeight(edge, pair.weight());
                evidence.put(edge, pair);
            }
            var matches = new HashMap<String, String>();
            long weight = 0;
            if (!evidence.isEmpty()) {
                var chosen = new MaximumWeightBipartiteMatching<>(graph, left, right).getMatching();
                for (var edge : chosen.getEdges()) {
                    var pair = evidence.get(edge);
                    if (pair == null || matches.putIfAbsent(pair.leftId(), pair.rightId()) != null) {
                        throw new IllegalStateException("Invalid weighted match: " + edge);
                    }
                    weight = Math.addExact(weight, pair.weight());
                }
            }
            return new WeightedMatch(correspondences(input.leftIds(), input.rightIds(), matches), weight);
        }
    }

    public static final class Allocate extends Operation<AllocationRequest, AllocationResult> {
        public Allocate(RuntimeBindings bindings) { super(bindings); }
        @Override protected AllocationResult execute(AllocationRequest request) throws InterruptedException {
            return new Search(request).solve();
        }
    }

    private static final class Search {
        private final AllocationRequest request;
        private final List<AllocationItem> items;
        private final int[][] eligible;
        private final long[] initial;
        private final long[] remaining;
        private final int[] placement;
        private final int[] order;
        private final int[] next;
        private final BigInteger[] demandLeft;
        private long visited;
        private long start;
        private long maxNanos;

        Search(AllocationRequest request) {
            this.request = request;
            items = request.items();
            var destinations = request.destinations();
            uniqueIds(items.stream().map(AllocationItem::id).toList());
            uniqueIds(destinations.stream().map(AllocationDestination::id).toList());
            if (request.maxNodes() <= 0 || request.maxMillis() <= 0) {
                throw new IllegalArgumentException("Search budgets must be positive");
            }
            var ids = new HashMap<String, Integer>();
            initial = new long[destinations.size()];
            for (int i = 0; i < initial.length; i++) {
                var destination = destinations.get(i);
                if (destination.capacity() < 0) throw new IllegalArgumentException("Negative capacity: " + destination.id());
                ids.put(destination.id(), i);
                initial[i] = destination.capacity();
            }
            remaining = initial.clone();
            eligible = new int[items.size()][];
            for (int i = 0; i < eligible.length; i++) {
                var item = items.get(i);
                if (item.demand() <= 0) throw new IllegalArgumentException("Nonpositive demand: " + item.id());
                uniqueIds(item.eligibleDestinations());
                eligible[i] = item.eligibleDestinations().stream().mapToInt(id -> {
                    var index = ids.get(id);
                    if (index == null) throw new IllegalArgumentException("Unknown destination: " + id);
                    return index;
                }).sorted().toArray();
            }
            order = IntStream.range(0, items.size()).boxed().sorted(Comparator
                    .comparingInt((Integer index) -> eligible[index].length)
                    .thenComparing(Comparator.comparingLong((Integer index) -> items.get(index).demand()).reversed()))
                    .mapToInt(Integer::intValue).toArray();
            placement = new int[items.size()];
            next = new int[items.size()];
            demandLeft = new BigInteger[items.size() + 1];
            demandLeft[items.size()] = BigInteger.ZERO;
            for (int i = items.size() - 1; i >= 0; i--) {
                demandLeft[i] = demandLeft[i + 1].add(BigInteger.valueOf(items.get(order[i]).demand()));
            }
        }

        AllocationResult solve() throws InterruptedException {
            start = System.nanoTime();
            maxNanos = TimeUnit.MILLISECONDS.toNanos(request.maxMillis());
            var capacity = Arrays.stream(initial).mapToObj(BigInteger::valueOf).reduce(BigInteger.ZERO, BigInteger::add);
            int depth = 0;
            boolean entered = false;
            while (true) {
                if (!entered) {
                    if (expired()) return result(AllocationStatus.TIME_LIMIT);
                    if (visited >= request.maxNodes()) return result(AllocationStatus.NODE_LIMIT);
                    visited++;
                    if (depth == order.length) return witness();
                    next[depth] = 0;
                    boolean impossible = demandLeft[depth].compareTo(capacity) > 0;
                    for (int i = depth; !impossible && i < order.length; i++) {
                        int candidate = order[i];
                        boolean fits = false;
                        for (int destination : eligible[candidate]) {
                            if (expired()) return result(AllocationStatus.TIME_LIMIT);
                            if (remaining[destination] >= items.get(candidate).demand()) {
                                fits = true;
                                break;
                            }
                        }
                        impossible = !fits;
                    }
                    if (impossible) next[depth] = eligible[order[depth]].length;
                    entered = true;
                }

                int item = order[depth];
                int[] options = eligible[item];
                long demand = items.get(item).demand();
                if (next[depth] < options.length) {
                    if (expired()) return result(AllocationStatus.TIME_LIMIT);
                    int destination = options[next[depth]++];
                    if (remaining[destination] >= demand) {
                        remaining[destination] -= demand;
                        capacity = capacity.subtract(BigInteger.valueOf(demand));
                        placement[item] = destination;
                        depth++;
                        entered = false;
                    }
                } else {
                    if (depth == 0) return result(AllocationStatus.INFEASIBLE);
                    int parent = order[--depth];
                    long restored = items.get(parent).demand();
                    remaining[placement[parent]] += restored;
                    capacity = capacity.add(BigInteger.valueOf(restored));
                }
            }
        }

        private boolean expired() throws InterruptedException {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Allocation search interrupted");
            return System.nanoTime() - start >= maxNanos;
        }

        private AllocationResult result(AllocationStatus status) {
            return new AllocationResult(status, List.of(), visited);
        }

        private AllocationResult witness() {
            long[] checked = initial.clone();
            var placements = new ArrayList<Placement>(items.size());
            for (int i = 0; i < items.size(); i++) {
                int destination = placement[i];
                long demand = items.get(i).demand();
                if (Arrays.binarySearch(eligible[i], destination) < 0 || checked[destination] < demand) {
                    throw new IllegalStateException("Search returned an invalid assignment");
                }
                checked[destination] -= demand;
                placements.add(new Placement(items.get(i).id(), request.destinations().get(destination).id()));
            }
            return new AllocationResult(AllocationStatus.FEASIBLE, placements, visited);
        }
    }
}
