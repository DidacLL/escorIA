package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.AllocationDestination;
import escoria.callable.learning.AllocationItem;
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
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.LongSupplier;

final class FeasibleAllocator extends Operation<AllocationRequest, AllocationResult> {
    private static final long NANOS_PER_MILLI = 1_000_000L;

    private record ItemSpec(int originalIndex, String id, long demand, int[] eligibleDests) {}

    private enum PruneOutcome {
        OK,
        PRUNED,
        TIME_LIMIT
    }

    private final LongSupplier nanoClock;

    FeasibleAllocator(RuntimeBindings bindings) {
        this(bindings, System::nanoTime);
    }

    FeasibleAllocator(RuntimeBindings bindings, LongSupplier nanoClock) {
        super(bindings);
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
    }

    @Override
    protected AllocationResult execute(AllocationRequest input) throws InterruptedException {
        if (input == null) {
            throw new IllegalArgumentException("AllocationRequest must not be null");
        }
        if (input.maxNodes() <= 0L) {
            throw new IllegalArgumentException("maxNodes must be positive: " + input.maxNodes());
        }
        if (input.maxMillis() <= 0L) {
            throw new IllegalArgumentException("maxMillis must be positive: " + input.maxMillis());
        }

        int numDestinations = input.destinations().size();
        Map<String, Integer> destIndexById = new HashMap<>(numDestinations * 2);
        long[] remainingCap = new long[numDestinations];
        for (int d = 0; d < numDestinations; d++) {
            AllocationDestination destination = input.destinations().get(d);
            if (destination == null) {
                throw new IllegalArgumentException("AllocationDestination must not be null");
            }
            if (destination.id().isBlank()) {
                throw new IllegalArgumentException("Destination ID must not be blank");
            }
            if (destination.capacity() < 0L) {
                throw new IllegalArgumentException(
                        "Destination capacity must not be negative for ID: " + destination.id());
            }
            if (destIndexById.putIfAbsent(destination.id(), d) != null) {
                throw new IllegalArgumentException("Duplicate destination ID: " + destination.id());
            }
            remainingCap[d] = destination.capacity();
        }

        int n = input.items().size();
        ItemSpec[] ordered = new ItemSpec[n];
        Set<String> seenItemIds = new HashSet<>(n * 2);
        for (int i = 0; i < n; i++) {
            AllocationItem item = input.items().get(i);
            if (item == null) {
                throw new IllegalArgumentException("AllocationItem must not be null");
            }
            if (item.id().isBlank()) {
                throw new IllegalArgumentException("Item ID must not be blank");
            }
            if (!seenItemIds.add(item.id())) {
                throw new IllegalArgumentException("Duplicate item ID: " + item.id());
            }
            if (item.demand() <= 0L) {
                throw new IllegalArgumentException(
                        "Item demand must be positive for ID: " + item.id());
            }
            boolean[] seenDest = new boolean[numDestinations];
            int[] eligibleDests = new int[item.eligibleDestinations().size()];
            int idx = 0;
            for (String destId : item.eligibleDestinations()) {
                if (destId == null) {
                    throw new IllegalArgumentException("Eligible destination ID must not be null");
                }
                Integer destIdx = destIndexById.get(destId);
                if (destIdx == null) {
                    throw new IllegalArgumentException(
                            "Unknown eligible destination '" + destId + "' for item: " + item.id());
                }
                if (seenDest[destIdx]) {
                    throw new IllegalArgumentException(
                            "Duplicate eligible destination '" + destId + "' for item: " + item.id());
                }
                seenDest[destIdx] = true;
                eligibleDests[idx++] = destIdx;
            }
            Arrays.sort(eligibleDests);
            ordered[i] = new ItemSpec(i, item.id(), item.demand(), eligibleDests);
        }

        long maxNodes = input.maxNodes();
        long maxNanos = input.maxMillis() > Long.MAX_VALUE / NANOS_PER_MILLI
                ? Long.MAX_VALUE
                : input.maxMillis() * NANOS_PER_MILLI;
        long startNanos = nanoClock.getAsLong();
        long visitedNodes = 0L;

        if (n == 0) {
            checkInterrupted();
            if (isTimeExceeded(startNanos, maxNanos)) {
                return new AllocationResult(AllocationStatus.TIME_LIMIT, List.of(), visitedNodes);
            }
            if (visitedNodes >= maxNodes) {
                return new AllocationResult(AllocationStatus.NODE_LIMIT, List.of(), visitedNodes);
            }
            visitedNodes++;
            return new AllocationResult(AllocationStatus.FEASIBLE, List.of(), visitedNodes);
        }

        Arrays.sort(ordered, Comparator
                .comparingInt((ItemSpec item) -> item.eligibleDests().length)
                .thenComparing(Comparator.comparingLong(ItemSpec::demand).reversed())
                .thenComparingInt(ItemSpec::originalIndex));

        BigInteger[] suffixDemand = new BigInteger[n + 1];
        suffixDemand[n] = BigInteger.ZERO;
        for (int i = n - 1; i >= 0; i--) {
            suffixDemand[i] = suffixDemand[i + 1].add(BigInteger.valueOf(ordered[i].demand()));
        }

        int[] destVisitStamp = new int[numDestinations];
        int stamp = 0;
        int[] nextOptionIdx = new int[n];
        int[] chosenDest = new int[n];
        Arrays.fill(chosenDest, -1);

        int depth = 0;
        boolean needEnter = true;

        while (true) {
            if (needEnter) {
                checkInterrupted();
                if (isTimeExceeded(startNanos, maxNanos)) {
                    return new AllocationResult(AllocationStatus.TIME_LIMIT, List.of(), visitedNodes);
                }
                if (visitedNodes >= maxNodes) {
                    return new AllocationResult(AllocationStatus.NODE_LIMIT, List.of(), visitedNodes);
                }
                visitedNodes++;

                if (depth == n) {
                    return verifiedFeasible(input, ordered, chosenDest, visitedNodes);
                }

                if (stamp == Integer.MAX_VALUE) {
                    Arrays.fill(destVisitStamp, 0);
                    stamp = 0;
                }
                PruneOutcome prune = checkPrunable(
                        ordered, depth, remainingCap, suffixDemand,
                        destVisitStamp, ++stamp, startNanos, maxNanos);
                if (prune == PruneOutcome.TIME_LIMIT) {
                    return new AllocationResult(AllocationStatus.TIME_LIMIT, List.of(), visitedNodes);
                }
                if (prune == PruneOutcome.PRUNED) {
                    if (depth == 0) {
                        return new AllocationResult(AllocationStatus.INFEASIBLE, List.of(), visitedNodes);
                    }
                    depth--;
                    int prevDest = chosenDest[depth];
                    remainingCap[prevDest] += ordered[depth].demand();
                    chosenDest[depth] = -1;
                    needEnter = false;
                    continue;
                }
                nextOptionIdx[depth] = 0;
                needEnter = false;
            }

            ItemSpec current = ordered[depth];
            int[] eligible = current.eligibleDests();
            int opt = nextOptionIdx[depth];
            long demand = current.demand();
            int pickedDest = -1;
            long loopTicks = 0L;
            while (opt < eligible.length) {
                if ((++loopTicks & 255L) == 0L) {
                    checkInterrupted();
                    if (isTimeExceeded(startNanos, maxNanos)) {
                        return new AllocationResult(AllocationStatus.TIME_LIMIT, List.of(), visitedNodes);
                    }
                }
                int d = eligible[opt++];
                if (remainingCap[d] >= demand) {
                    pickedDest = d;
                    break;
                }
            }
            nextOptionIdx[depth] = opt;

            if (pickedDest >= 0) {
                remainingCap[pickedDest] -= demand;
                chosenDest[depth] = pickedDest;
                depth++;
                needEnter = true;
            } else {
                if (depth == 0) {
                    return new AllocationResult(AllocationStatus.INFEASIBLE, List.of(), visitedNodes);
                }
                depth--;
                int prevDest = chosenDest[depth];
                remainingCap[prevDest] += ordered[depth].demand();
                chosenDest[depth] = -1;
                needEnter = false;
            }
        }
    }

    private PruneOutcome checkPrunable(
            ItemSpec[] ordered,
            int depth,
            long[] remainingCap,
            BigInteger[] suffixDemand,
            int[] destVisitStamp,
            int stamp,
            long startNanos,
            long maxNanos) throws InterruptedException {
        BigInteger reachableCap = BigInteger.ZERO;
        long loopTicks = 0L;
        for (int i = depth; i < ordered.length; i++) {
            ItemSpec item = ordered[i];
            long demand = item.demand();
            boolean hasEligibleWithCapacity = false;
            for (int d : item.eligibleDests()) {
                if ((++loopTicks & 255L) == 0L) {
                    checkInterrupted();
                    if (isTimeExceeded(startNanos, maxNanos)) {
                        return PruneOutcome.TIME_LIMIT;
                    }
                }
                long cap = remainingCap[d];
                if (cap >= demand) {
                    hasEligibleWithCapacity = true;
                }
                if (destVisitStamp[d] != stamp) {
                    destVisitStamp[d] = stamp;
                    if (cap > 0L) {
                        reachableCap = reachableCap.add(BigInteger.valueOf(cap));
                    }
                }
            }
            if (!hasEligibleWithCapacity) {
                return PruneOutcome.PRUNED;
            }
        }
        if (suffixDemand[depth].compareTo(reachableCap) > 0) {
            return PruneOutcome.PRUNED;
        }
        return PruneOutcome.OK;
    }

    private static AllocationResult verifiedFeasible(
            AllocationRequest request,
            ItemSpec[] ordered,
            int[] chosenDest,
            long visitedNodes) {
        int n = ordered.length;
        int[] destByOriginalIndex = new int[n];
        Arrays.fill(destByOriginalIndex, -1);
        for (int k = 0; k < n; k++) {
            int origIdx = ordered[k].originalIndex();
            if (destByOriginalIndex[origIdx] != -1) {
                throw new IllegalStateException("Duplicate placement in internal allocation witness");
            }
            destByOriginalIndex[origIdx] = chosenDest[k];
        }

        long[] verifyCap = new long[request.destinations().size()];
        for (int d = 0; d < verifyCap.length; d++) {
            verifyCap[d] = request.destinations().get(d).capacity();
        }

        List<Placement> placements = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int destIdx = destByOriginalIndex[i];
            if (destIdx < 0 || destIdx >= verifyCap.length) {
                throw new IllegalStateException("Missing placement for item index: " + i);
            }
            AllocationItem item = request.items().get(i);
            String destId = request.destinations().get(destIdx).id();
            if (!item.eligibleDestinations().contains(destId)) {
                throw new IllegalStateException(
                        "Witness assigned ineligible destination '" + destId + "' to item: " + item.id());
            }
            long updated = verifyCap[destIdx] - item.demand();
            if (updated < 0L) {
                throw new IllegalStateException(
                        "Witness exceeded capacity of destination '" + destId + "'");
            }
            verifyCap[destIdx] = updated;
            placements.add(new Placement(item.id(), destId));
        }
        return new AllocationResult(AllocationStatus.FEASIBLE, placements, visitedNodes);
    }

    private boolean isTimeExceeded(long startNanos, long maxNanos) {
        return (nanoClock.getAsLong() - startNanos) >= maxNanos;
    }

    private static void checkInterrupted() throws InterruptedException {
        if (Thread.interrupted()) {
            throw new InterruptedException("Allocation search interrupted");
        }
    }
}
