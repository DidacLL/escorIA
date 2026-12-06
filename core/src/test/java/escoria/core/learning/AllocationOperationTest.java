package escoria.core.learning;

import escoria.callable.learning.AllocationDestination;
import escoria.callable.learning.AllocationItem;
import escoria.callable.learning.AllocationRequest;
import escoria.callable.learning.AllocationResult;
import escoria.callable.learning.AllocationStatus;
import escoria.callable.learning.Placement;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AllocationOperationTest {
    @Test
    void handlesSpecFixturesAndEdgeCases() throws Exception {
        var allocator = new FeasibleAllocator(LearningTestSupport.DIRECT_BINDINGS);

        // Spec single-item fixture -> visitedNodes == 2
        AllocationResult single = allocator.call(new AllocationRequest(
                List.of(new AllocationItem("a", 2L, List.of("x"))),
                List.of(new AllocationDestination("x", 2L)),
                10L, 1000L));
        assertEquals(AllocationStatus.FEASIBLE, single.status());
        assertEquals(List.of(new Placement("a", "x")), single.placements());
        assertEquals(2L, single.visitedNodes());

        // Spec greedy counterexample: X=5, Y=4; a=4, b=3, c=2 -> a->Y, b->X, c->X
        AllocationResult greedyCounter = allocator.call(new AllocationRequest(
                List.of(
                        new AllocationItem("a", 4L, List.of("X", "Y")),
                        new AllocationItem("b", 3L, List.of("X", "Y")),
                        new AllocationItem("c", 2L, List.of("X", "Y"))),
                List.of(new AllocationDestination("X", 5L), new AllocationDestination("Y", 4L)),
                100L, 1000L));
        assertEquals(AllocationStatus.FEASIBLE, greedyCounter.status());
        assertEquals(List.of(
                new Placement("a", "Y"),
                new Placement("b", "X"),
                new Placement("c", "X")), greedyCounter.placements());

        // Impossible packing despite total capacity == total demand (4+4 vs 3+3+2)
        AllocationResult impossible = allocator.call(new AllocationRequest(
                List.of(
                        new AllocationItem("a", 3L, List.of("X", "Y")),
                        new AllocationItem("b", 3L, List.of("X", "Y")),
                        new AllocationItem("c", 2L, List.of("X", "Y"))),
                List.of(new AllocationDestination("X", 4L), new AllocationDestination("Y", 4L)),
                100L, 1000L));
        assertEquals(AllocationStatus.INFEASIBLE, impossible.status());
        assertTrue(impossible.placements().isEmpty());

        // Empty items (even with no destinations) -> FEASIBLE([], visitedNodes = 1)
        AllocationResult emptyItems = allocator.call(new AllocationRequest(
                List.of(), List.of(), 1L, 1000L));
        assertEquals(AllocationStatus.FEASIBLE, emptyItems.status());
        assertTrue(emptyItems.placements().isEmpty());
        assertEquals(1L, emptyItems.visitedNodes());

        // Empty eligibleDestinations -> INFEASIBLE
        AllocationResult noEligible = allocator.call(new AllocationRequest(
                List.of(new AllocationItem("a", 1L, List.of())),
                List.of(new AllocationDestination("X", 10L)),
                10L, 1000L));
        assertEquals(AllocationStatus.INFEASIBLE, noEligible.status());

        // Zero capacity destination
        AllocationResult zeroCap = allocator.call(new AllocationRequest(
                List.of(new AllocationItem("a", 1L, List.of("Z"))),
                List.of(new AllocationDestination("Z", 0L)),
                10L, 1000L));
        assertEquals(AllocationStatus.INFEASIBLE, zeroCap.status());

        // Destination ordering independence: item lists ["Y", "X"], destinations are [X, Y] -> tries X first
        AllocationResult destOrder = allocator.call(new AllocationRequest(
                List.of(new AllocationItem("a", 2L, List.of("Y", "X"))),
                List.of(new AllocationDestination("X", 5L), new AllocationDestination("Y", 5L)),
                10L, 1000L));
        assertEquals(AllocationStatus.FEASIBLE, destOrder.status());
        assertEquals(List.of(new Placement("a", "X")), destOrder.placements());

        // BigInteger overflow-safe pruning: two Long.MAX_VALUE demands vs two Long.MAX_VALUE capacities
        AllocationResult huge = allocator.call(new AllocationRequest(
                List.of(
                        new AllocationItem("i1", Long.MAX_VALUE, List.of("d1", "d2")),
                        new AllocationItem("i2", Long.MAX_VALUE, List.of("d1", "d2"))),
                List.of(
                        new AllocationDestination("d1", Long.MAX_VALUE),
                        new AllocationDestination("d2", Long.MAX_VALUE)),
                100L, 1000L));
        assertEquals(AllocationStatus.FEASIBLE, huge.status());
        assertEquals(List.of(new Placement("i1", "d1"), new Placement("i2", "d2")), huge.placements());
    }

    @Test
    void enforcesNodeLimitTimeLimitPrecedenceAndInterruption() throws Exception {
        // NODE_LIMIT on greedy counterexample with maxNodes = 1
        var allocator = new FeasibleAllocator(LearningTestSupport.DIRECT_BINDINGS);
        AllocationResult nodeLimit = allocator.call(new AllocationRequest(
                List.of(
                        new AllocationItem("a", 4L, List.of("X", "Y")),
                        new AllocationItem("b", 3L, List.of("X", "Y")),
                        new AllocationItem("c", 2L, List.of("X", "Y"))),
                List.of(new AllocationDestination("X", 5L), new AllocationDestination("Y", 4L)),
                1L, 60_000L));
        assertEquals(AllocationStatus.NODE_LIMIT, nodeLimit.status());
        assertTrue(nodeLimit.placements().isEmpty());
        assertEquals(1L, nodeLimit.visitedNodes());

        // Deterministic fake-clock TIME_LIMIT (zero Thread.sleep) taking precedence over NODE_LIMIT
        AtomicInteger ticks = new AtomicInteger();
        var timedAllocator = new FeasibleAllocator(
                LearningTestSupport.DIRECT_BINDINGS,
                () -> ticks.getAndIncrement() < 2 ? 0L : 5_000_000L);
        AllocationResult timeWins = timedAllocator.call(new AllocationRequest(
                List.of(
                        new AllocationItem("a", 4L, List.of("X", "Y")),
                        new AllocationItem("b", 3L, List.of("X", "Y"))),
                List.of(new AllocationDestination("X", 5L), new AllocationDestination("Y", 4L)),
                1L, 5L));
        assertEquals(AllocationStatus.TIME_LIMIT, timeWins.status());
        assertTrue(timeWins.placements().isEmpty());
        assertEquals(1L, timeWins.visitedNodes());

        // Pre-interrupted thread propagates InterruptedException
        AtomicLong constantClock = new AtomicLong(0L);
        var interruptingAllocator = new FeasibleAllocator(
                LearningTestSupport.DIRECT_BINDINGS, constantClock::get);
        Thread.currentThread().interrupt();
        try {
            assertThrows(InterruptedException.class, () -> interruptingAllocator.call(new AllocationRequest(
                    List.of(new AllocationItem("a", 1L, List.of("X"))),
                    List.of(new AllocationDestination("X", 1L)),
                    10L, 1000L)));
        } finally {
            Thread.interrupted(); // defensive clear in case assertion fails
        }
    }

    @Test
    void validatesAllRequestConstraints() {
        var allocator = new FeasibleAllocator(LearningTestSupport.DIRECT_BINDINGS);

        assertThrows(IllegalArgumentException.class, () -> allocator.call(null));
        assertThrows(IllegalArgumentException.class, () -> allocator.call(
                new AllocationRequest(List.of(), List.of(), 0L, 10L)));
        assertThrows(IllegalArgumentException.class, () -> allocator.call(
                new AllocationRequest(List.of(), List.of(), 10L, 0L)));
        assertThrows(IllegalArgumentException.class, () -> allocator.call(
                new AllocationRequest(List.of(), List.of(new AllocationDestination(" ", 1L)), 10L, 10L)));
        assertThrows(IllegalArgumentException.class, () -> allocator.call(
                new AllocationRequest(List.of(), List.of(new AllocationDestination("X", -1L)), 10L, 10L)));
        assertThrows(IllegalArgumentException.class, () -> allocator.call(
                new AllocationRequest(List.of(), List.of(
                        new AllocationDestination("X", 1L), new AllocationDestination("X", 2L)), 10L, 10L)));
        assertThrows(IllegalArgumentException.class, () -> allocator.call(
                new AllocationRequest(List.of(new AllocationItem(" ", 1L, List.of())), List.of(), 10L, 10L)));
        assertThrows(IllegalArgumentException.class, () -> allocator.call(
                new AllocationRequest(List.of(new AllocationItem("a", 0L, List.of())), List.of(), 10L, 10L)));
        assertThrows(IllegalArgumentException.class, () -> allocator.call(
                new AllocationRequest(List.of(
                        new AllocationItem("a", 1L, List.of()), new AllocationItem("a", 1L, List.of())),
                        List.of(), 10L, 10L)));
        assertThrows(IllegalArgumentException.class, () -> allocator.call(
                new AllocationRequest(List.of(new AllocationItem("a", 1L, List.of("MISSING"))),
                        List.of(new AllocationDestination("X", 1L)), 10L, 10L)));
        assertThrows(IllegalArgumentException.class, () -> allocator.call(
                new AllocationRequest(List.of(new AllocationItem("a", 1L, List.of("X", "X"))),
                        List.of(new AllocationDestination("X", 1L)), 10L, 10L)));
    }

    @Test
    void matchesExhaustiveBruteForceOracleOnRandomizedSmallInstances() throws Exception {
        var allocator = new FeasibleAllocator(LearningTestSupport.DIRECT_BINDINGS);
        Random random = new Random(20261206L);

        for (int trial = 0; trial < 120; trial++) {
            int numDests = 1 + random.nextInt(3); // 1..3
            int numItems = 1 + random.nextInt(5); // 1..5

            List<AllocationDestination> destinations = new ArrayList<>();
            for (int d = 0; d < numDests; d++) {
                destinations.add(new AllocationDestination("D" + d, random.nextInt(9)));
            }

            List<AllocationItem> items = new ArrayList<>();
            for (int i = 0; i < numItems; i++) {
                List<String> eligible = new ArrayList<>();
                for (int d = 0; d < numDests; d++) {
                    if (random.nextBoolean()) {
                        eligible.add("D" + d);
                    }
                }
                items.add(new AllocationItem("I" + i, 1L + random.nextInt(6), eligible));
            }

            AllocationRequest request = new AllocationRequest(items, destinations, 100_000L, 5_000L);
            AllocationResult actual = allocator.call(request);
            boolean oracleFeasible = bruteForceFeasible(0, items, destinations, new long[numDests]);

            if (oracleFeasible) {
                assertEquals(AllocationStatus.FEASIBLE, actual.status(), "Missed feasible instance on trial " + trial);
                verifyWitness(request, actual.placements());
            } else {
                assertEquals(AllocationStatus.INFEASIBLE, actual.status(), "Claimed feasible on infeasible trial " + trial);
                assertTrue(actual.placements().isEmpty());
            }
        }
    }

    private static boolean bruteForceFeasible(
            int idx,
            List<AllocationItem> items,
            List<AllocationDestination> destinations,
            long[] used) {
        if (idx == items.size()) {
            return true;
        }
        AllocationItem item = items.get(idx);
        for (int d = 0; d < destinations.size(); d++) {
            AllocationDestination dest = destinations.get(d);
            if (item.eligibleDestinations().contains(dest.id())
                    && used[d] + item.demand() <= dest.capacity()) {
                used[d] += item.demand();
                if (bruteForceFeasible(idx + 1, items, destinations, used)) {
                    return true;
                }
                used[d] -= item.demand();
            }
        }
        return false;
    }

    private static void verifyWitness(AllocationRequest request, List<Placement> placements) {
        assertEquals(request.items().size(), placements.size());
        Map<String, Long> remaining = new HashMap<>();
        for (AllocationDestination d : request.destinations()) {
            remaining.put(d.id(), d.capacity());
        }
        for (int i = 0; i < request.items().size(); i++) {
            AllocationItem item = request.items().get(i);
            Placement placement = placements.get(i);
            assertEquals(item.id(), placement.itemId(), "Witness must preserve original item order");
            assertTrue(item.eligibleDestinations().contains(placement.destinationId()));
            long updated = remaining.get(placement.destinationId()) - item.demand();
            assertTrue(updated >= 0L);
            remaining.put(placement.destinationId(), updated);
        }
    }
}
