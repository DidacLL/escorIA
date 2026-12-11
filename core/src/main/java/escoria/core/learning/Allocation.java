package escoria.core.learning;

import escoria.callable.learning.AllocationRequest;
import escoria.callable.learning.AllocationResult;
import escoria.callable.learning.AllocationStatus;
import escoria.callable.learning.Placement;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

public final class Allocation {
    private Allocation() {}

    public static AllocationResult search(AllocationRequest request) throws InterruptedException {
        return search(request, System::nanoTime);
    }

    static AllocationResult search(AllocationRequest request, LongSupplier clock) throws InterruptedException {
        if (request.maxNodes() <= 0 || request.maxMillis() <= 0) {
            throw new IllegalArgumentException("Allocation node and time budgets must be positive");
        }
        var destinationIndices = new HashMap<String, Integer>();
        var capacities = new long[request.destinations().size()];
        BigInteger totalCapacity = BigInteger.ZERO;
        for (int index = 0; index < capacities.length; index++) {
            var destination = request.destinations().get(index);
            if (destination.id().isBlank() || destination.capacity() < 0
                    || destinationIndices.putIfAbsent(destination.id(), index) != null) {
                throw new IllegalArgumentException("Expected a unique destination ID and nonnegative capacity: "
                        + destination.id());
            }
            capacities[index] = destination.capacity();
            totalCapacity = totalCapacity.add(BigInteger.valueOf(destination.capacity()));
        }

        var items = new ArrayList<Item>(request.items().size());
        var itemIds = new HashSet<String>();
        BigInteger totalDemand = BigInteger.ZERO;
        for (int index = 0; index < request.items().size(); index++) {
            var item = request.items().get(index);
            if (item.id().isBlank() || item.demand() <= 0 || !itemIds.add(item.id())) {
                throw new IllegalArgumentException("Expected a unique item ID and positive demand: " + item.id());
            }
            var used = new HashSet<Integer>();
            int[] eligible = new int[item.eligibleDestinations().size()];
            for (int option = 0; option < eligible.length; option++) {
                String id = item.eligibleDestinations().get(option);
                Integer destination = destinationIndices.get(id);
                if (destination == null || !used.add(destination)) {
                    throw new IllegalArgumentException("Unknown or duplicate destination " + id + " for " + item.id());
                }
                eligible[option] = destination;
            }
            Arrays.sort(eligible);
            items.add(new Item(index, item.demand(), eligible));
            totalDemand = totalDemand.add(BigInteger.valueOf(item.demand()));
        }
        items.sort(Comparator.comparingInt((Item item) -> item.eligible().length)
                .thenComparing(Comparator.comparingLong(Item::demand).reversed()).thenComparingInt(Item::index));
        // At every node the assigned demand reduces both totals by the same amount.
        boolean enoughTotalCapacity = totalCapacity.compareTo(totalDemand) >= 0;
        return new Search(request, items, capacities, clock).run(enoughTotalCapacity);
    }

    private record Item(int index, long demand, int[] eligible) {}

    private static final class Search {
        private final AllocationRequest request;
        private final List<Item> items;
        private final long[] remaining;
        private final int[] nextOption;
        private final int[] assignments;
        private final LongSupplier clock;
        private final long maxNanos;
        private long started;
        private long visited;

        Search(AllocationRequest request, List<Item> items, long[] capacities, LongSupplier clock) {
            this.request = request;
            this.items = items;
            this.remaining = capacities;
            this.nextOption = new int[items.size()];
            this.assignments = new int[items.size()];
            this.clock = clock;
            this.maxNanos = TimeUnit.MILLISECONDS.toNanos(request.maxMillis());
        }

        AllocationResult run(boolean enoughTotalCapacity) throws InterruptedException {
            started = clock.getAsLong();
            if (elapsed()) return stopped(AllocationStatus.TIME_LIMIT);
            visited = 1; // The empty partial assignment is a search node.
            if (!enoughTotalCapacity) return stopped(AllocationStatus.INFEASIBLE);

            int depth = 0;
            boolean entered = true;
            while (depth >= 0) {
                if (depth == items.size()) return witness();
                Item item = items.get(depth);
                if (entered) {
                    var pruning = prune(depth);
                    if (pruning == AllocationStatus.TIME_LIMIT) return stopped(pruning);
                    nextOption[depth] = pruning == AllocationStatus.INFEASIBLE ? item.eligible().length : 0;
                }

                boolean descended = false;
                while (nextOption[depth] < item.eligible().length) {
                    if (elapsed()) return stopped(AllocationStatus.TIME_LIMIT);
                    int destination = item.eligible()[nextOption[depth]++];
                    if (remaining[destination] < item.demand()) continue;
                    if (visited == request.maxNodes()) return stopped(AllocationStatus.NODE_LIMIT);
                    remaining[destination] -= item.demand();
                    assignments[item.index()] = destination;
                    visited++;
                    depth++;
                    descended = true;
                    break;
                }
                if (!descended) {
                    depth--;
                    if (depth >= 0) {
                        Item parent = items.get(depth);
                        remaining[assignments[parent.index()]] += parent.demand();
                    }
                }
                entered = descended;
            }
            return stopped(AllocationStatus.INFEASIBLE);
        }

        private AllocationStatus prune(int depth) throws InterruptedException {
            for (int pending = depth; pending < items.size(); pending++) {
                if (elapsed()) return AllocationStatus.TIME_LIMIT;
                Item item = items.get(pending);
                boolean hasCapacity = false;
                for (int destination : item.eligible()) {
                    if (elapsed()) return AllocationStatus.TIME_LIMIT;
                    if (remaining[destination] >= item.demand()) {
                        hasCapacity = true;
                        break;
                    }
                }
                if (!hasCapacity) return AllocationStatus.INFEASIBLE;
            }
            return null;
        }

        private boolean elapsed() throws InterruptedException {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Allocation search interrupted");
            return clock.getAsLong() - started >= maxNanos;
        }

        private AllocationResult stopped(AllocationStatus status) {
            return new AllocationResult(status, List.of(), visited);
        }

        private AllocationResult witness() {
            var placements = new ArrayList<Placement>(assignments.length);
            long[] capacity = request.destinations().stream().mapToLong(destination -> destination.capacity()).toArray();
            for (int index = 0; index < assignments.length; index++) {
                var item = request.items().get(index);
                int destinationIndex = assignments[index];
                String destinationId = request.destinations().get(destinationIndex).id();
                if (!item.eligibleDestinations().contains(destinationId) || capacity[destinationIndex] < item.demand()) {
                    throw new IllegalStateException("Allocation produced an invalid placement for " + item.id());
                }
                capacity[destinationIndex] -= item.demand();
                placements.add(new Placement(item.id(), destinationId));
            }
            return new AllocationResult(AllocationStatus.FEASIBLE, placements, visited);
        }
    }
}
