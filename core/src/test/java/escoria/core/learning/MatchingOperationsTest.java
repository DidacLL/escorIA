package escoria.core.learning;

import escoria.callable.learning.Correspondences;
import escoria.callable.learning.KeyedItem;
import escoria.callable.learning.MatchKeysRequest;
import escoria.callable.learning.MatchedPair;
import escoria.callable.learning.PairEvidence;
import escoria.callable.learning.WeightedMatch;
import escoria.callable.learning.WeightedMatchRequest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MatchingOperationsTest {
    @Test
    void matchKeysFollowsExactPolicyRepeatedKeysAndOrdering() throws Exception {
        var matcher = new KeyMatcher(LearningTestSupport.DIRECT_BINDINGS);

        // Spec duplicate-key fixture: two left "k" and one right "k" -> all three unmatched
        Correspondences dup = matcher.call(new MatchKeysRequest(
                List.of(new KeyedItem("l1", "k"), new KeyedItem("l2", "k")),
                List.of(new KeyedItem("r1", "k"))));
        assertTrue(dup.pairs().isEmpty());
        assertEquals(List.of("l1", "l2"), dup.unmatchedLeft());
        assertEquals(List.of("r1"), dup.unmatchedRight());

        // Exact string equality (NFC vs NFD distinct, whitespace distinct, shared ID across sides allowed)
        Correspondences unicode = matcher.call(new MatchKeysRequest(
                List.of(
                        new KeyedItem("shared", "caf\u00e9"),
                        new KeyedItem("l2", " k "),
                        new KeyedItem("l3", "dupR")),
                List.of(
                        new KeyedItem("r1", "cafe\u0301"),
                        new KeyedItem("r2", "k"),
                        new KeyedItem("shared", "caf\u00e9"),
                        new KeyedItem("r3", "dupR"),
                        new KeyedItem("r4", "dupR"))));
        assertEquals(List.of(new MatchedPair("shared", "shared")), unicode.pairs());
        assertEquals(List.of("l2", "l3"), unicode.unmatchedLeft());
        assertEquals(List.of("r1", "r2", "r3", "r4"), unicode.unmatchedRight());

        // Empty left/right
        Correspondences emptyLeft = matcher.call(new MatchKeysRequest(
                List.of(), List.of(new KeyedItem("r1", "k"))));
        assertTrue(emptyLeft.pairs().isEmpty());
        assertTrue(emptyLeft.unmatchedLeft().isEmpty());
        assertEquals(List.of("r1"), emptyLeft.unmatchedRight());
    }

    @Test
    void matchKeysValidatesIdsAndKeys() {
        var matcher = new KeyMatcher(LearningTestSupport.DIRECT_BINDINGS);
        assertThrows(IllegalArgumentException.class, () -> matcher.call(null));
        assertThrows(IllegalArgumentException.class, () -> matcher.call(
                new MatchKeysRequest(List.of(new KeyedItem(" ", "k")), List.of())));
        assertThrows(IllegalArgumentException.class, () -> matcher.call(
                new MatchKeysRequest(List.of(new KeyedItem("a", " ")), List.of())));
        assertThrows(IllegalArgumentException.class, () -> matcher.call(
                new MatchKeysRequest(
                        List.of(new KeyedItem("a", "k1"), new KeyedItem("a", "k2")),
                        List.of())));
        assertThrows(IllegalArgumentException.class, () -> matcher.call(
                new MatchKeysRequest(
                        List.of(),
                        List.of(new KeyedItem("b", "k1"), new KeyedItem("b", "k2")))));
    }

    @Test
    void matchWeightedSolvesSpecFixturesSharedIdsAndLongTotalOverflowBoundary() throws Exception {
        var matcher = new WeightedMatcher(LearningTestSupport.DIRECT_BINDINGS);

        // Conflicting fixture 1: A-X=9, A-Y=8, B-X=8 -> A-Y, B-X (16)
        WeightedMatch f1 = matcher.call(new WeightedMatchRequest(
                List.of("A", "B"),
                List.of("X", "Y"),
                List.of(
                        new PairEvidence("A", "X", 9),
                        new PairEvidence("A", "Y", 8),
                        new PairEvidence("B", "X", 8))));
        assertEquals(16L, f1.totalWeight());
        assertEquals(List.of(new MatchedPair("A", "Y"), new MatchedPair("B", "X")), f1.matches().pairs());
        assertTrue(f1.matches().unmatchedLeft().isEmpty());
        assertTrue(f1.matches().unmatchedRight().isEmpty());

        // Conflicting fixture 2: total weight beats cardinality (A-X=100, A-Y=1, B-X=1 -> A-X only, 100)
        WeightedMatch f2 = matcher.call(new WeightedMatchRequest(
                List.of("A", "B"),
                List.of("X", "Y"),
                List.of(
                        new PairEvidence("A", "X", 100),
                        new PairEvidence("A", "Y", 1),
                        new PairEvidence("B", "X", 1))));
        assertEquals(100L, f2.totalWeight());
        assertEquals(List.of(new MatchedPair("A", "X")), f2.matches().pairs());
        assertEquals(List.of("B"), f2.matches().unmatchedLeft());
        assertEquals(List.of("Y"), f2.matches().unmatchedRight());

        // Same string IDs on left and right + weights summing > Integer.MAX_VALUE
        WeightedMatch huge = matcher.call(new WeightedMatchRequest(
                List.of("n1", "n2", "isoL"),
                List.of("n1", "n2", "isoR"),
                List.of(
                        new PairEvidence("n1", "n1", Integer.MAX_VALUE),
                        new PairEvidence("n2", "n2", Integer.MAX_VALUE),
                        new PairEvidence("n1", "n2", 5))));
        assertEquals(2L * Integer.MAX_VALUE, huge.totalWeight());
        assertEquals(List.of(new MatchedPair("n1", "n1"), new MatchedPair("n2", "n2")), huge.matches().pairs());
        assertEquals(List.of("isoL"), huge.matches().unmatchedLeft());
        assertEquals(List.of("isoR"), huge.matches().unmatchedRight());

        // Empty evidence short-circuit
        WeightedMatch noEdges = matcher.call(new WeightedMatchRequest(
                List.of("L1", "L2"), List.of("R1"), List.of()));
        assertEquals(0L, noEdges.totalWeight());
        assertTrue(noEdges.matches().pairs().isEmpty());
        assertEquals(List.of("L1", "L2"), noEdges.matches().unmatchedLeft());
        assertEquals(List.of("R1"), noEdges.matches().unmatchedRight());
    }

    @Test
    void matchWeightedValidatesInputsEvenWhenShortCircuitable() {
        var matcher = new WeightedMatcher(LearningTestSupport.DIRECT_BINDINGS);
        assertThrows(IllegalArgumentException.class, () -> matcher.call(null));
        assertThrows(IllegalArgumentException.class, () -> matcher.call(
                new WeightedMatchRequest(List.of(" "), List.of("R"), List.of())));
        assertThrows(IllegalArgumentException.class, () -> matcher.call(
                new WeightedMatchRequest(List.of("L", "L"), List.of("R"), List.of())));
        assertThrows(IllegalArgumentException.class, () -> matcher.call(
                new WeightedMatchRequest(List.of("L"), List.of("R", "R"), List.of())));
        assertThrows(IllegalArgumentException.class, () -> matcher.call(
                new WeightedMatchRequest(List.of(), List.of("R"),
                        List.of(new PairEvidence("L", "R", 1)))));
        assertThrows(IllegalArgumentException.class, () -> matcher.call(
                new WeightedMatchRequest(List.of("L"), List.of("R"),
                        List.of(new PairEvidence("L", "UNKNOWN", 1)))));
        assertThrows(IllegalArgumentException.class, () -> matcher.call(
                new WeightedMatchRequest(List.of("L"), List.of("R"),
                        List.of(new PairEvidence("L", "R", 0)))));
        assertThrows(IllegalArgumentException.class, () -> matcher.call(
                new WeightedMatchRequest(List.of("L"), List.of("R"),
                        List.of(new PairEvidence("L", "R", -3)))));
        assertThrows(IllegalArgumentException.class, () -> matcher.call(
                new WeightedMatchRequest(List.of("L"), List.of("R"),
                        List.of(new PairEvidence("L", "R", 5), new PairEvidence("L", "R", 7)))));
    }

    @Test
    void matchWeightedMatchesBruteForceOracleAcrossAll512ThreeByThreeMasksAndRandomGraphs() throws Exception {
        var matcher = new WeightedMatcher(LearningTestSupport.DIRECT_BINDINGS);

        // Exhaustive 3x3: all 512 edge masks with varied conflicting positive weights
        List<String> left3 = List.of("L0", "L1", "L2");
        List<String> right3 = List.of("R0", "R1", "R2");
        int[][] fixedWeights = {
                {9, 8, 3},
                {8, 4, 7},
                {2, 6, 5}
        };
        for (int mask = 0; mask < (1 << 9); mask++) {
            List<PairEvidence> evidence = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) {
                    if ((mask & (1 << (i * 3 + j))) != 0) {
                        evidence.add(new PairEvidence(left3.get(i), right3.get(j), fixedWeights[i][j]));
                    }
                }
            }
            verifyAgainstBruteForce(matcher, left3, right3, evidence);
        }

        // Randomized 4x4, 4x5, 5x5 graphs with equal-optimum ties and isolated vertices
        Random random = new Random(20261206L);
        for (int trial = 0; trial < 80; trial++) {
            int nLeft = 2 + random.nextInt(4);  // 2..5
            int nRight = 2 + random.nextInt(4); // 2..5
            List<String> left = new ArrayList<>();
            for (int i = 0; i < nLeft; i++) left.add("L" + i);
            List<String> right = new ArrayList<>();
            for (int j = 0; j < nRight; j++) right.add("R" + j);

            List<PairEvidence> evidence = new ArrayList<>();
            for (int i = 0; i < nLeft; i++) {
                for (int j = 0; j < nRight; j++) {
                    if (random.nextDouble() < 0.6) {
                        int weight = 1 + random.nextInt(25);
                        evidence.add(new PairEvidence(left.get(i), right.get(j), weight));
                    }
                }
            }
            verifyAgainstBruteForce(matcher, left, right, evidence);
        }
    }

    private static void verifyAgainstBruteForce(
            WeightedMatcher matcher,
            List<String> left,
            List<String> right,
            List<PairEvidence> evidence) throws Exception {
        WeightedMatch actual = matcher.call(new WeightedMatchRequest(left, right, evidence));

        Map<String, Integer> leftPos = new HashMap<>();
        for (int i = 0; i < left.size(); i++) leftPos.put(left.get(i), i);
        Map<String, Integer> rightPos = new HashMap<>();
        for (int j = 0; j < right.size(); j++) rightPos.put(right.get(j), j);

        int[][] w = new int[left.size()][right.size()];
        for (PairEvidence e : evidence) {
            w[leftPos.get(e.leftId())][rightPos.get(e.rightId())] = e.weight();
        }

        long expectedOpt = bruteForceMaxWeight(0, new boolean[right.size()], w);
        assertEquals(expectedOpt, actual.totalWeight(), "Suboptimal weight for evidence: " + evidence);

        // Verify pairs ordering, membership, 1-to-1 invariant, and exact weight sum
        long sum = 0L;
        int prevLeftIdx = -1;
        Set<String> matchedLeft = new HashSet<>();
        Set<String> matchedRight = new HashSet<>();
        for (MatchedPair pair : actual.matches().pairs()) {
            Integer li = leftPos.get(pair.leftId());
            Integer ri = rightPos.get(pair.rightId());
            assertTrue(li != null && ri != null, "Invalid ID in pair: " + pair);
            assertTrue(li > prevLeftIdx, "Pairs must be ordered by leftIds input order");
            prevLeftIdx = li;
            assertTrue(matchedLeft.add(pair.leftId()), "Duplicate matched left: " + pair.leftId());
            assertTrue(matchedRight.add(pair.rightId()), "Duplicate matched right: " + pair.rightId());
            assertTrue(w[li][ri] > 0, "Selected non-existent edge: " + pair);
            sum += w[li][ri];
        }
        assertEquals(expectedOpt, sum);

        List<String> expectedUnmatchedLeft = left.stream().filter(id -> !matchedLeft.contains(id)).toList();
        List<String> expectedUnmatchedRight = right.stream().filter(id -> !matchedRight.contains(id)).toList();
        assertEquals(expectedUnmatchedLeft, actual.matches().unmatchedLeft());
        assertEquals(expectedUnmatchedRight, actual.matches().unmatchedRight());
    }

    private static long bruteForceMaxWeight(int leftIdx, boolean[] usedRight, int[][] w) {
        if (leftIdx == w.length) {
            return 0L;
        }
        long best = bruteForceMaxWeight(leftIdx + 1, usedRight, w);
        for (int j = 0; j < usedRight.length; j++) {
            if (!usedRight[j] && w[leftIdx][j] > 0) {
                usedRight[j] = true;
                best = Math.max(best, w[leftIdx][j] + bruteForceMaxWeight(leftIdx + 1, usedRight, w));
                usedRight[j] = false;
            }
        }
        return best;
    }
}
