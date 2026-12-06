package escoria.core.learning;

import escoria.callable.learning.Estimate;
import escoria.callable.learning.MeanState;
import escoria.callable.learning.Observations;
import escoria.callable.learning.UpdateMeanRequest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EstimationOperationsTest {
    @Test
    void meanAndMedianHandleEmptyAndExactFixtures() throws Exception {
        var meanOp = new MeanEstimator(LearningTestSupport.DIRECT_BINDINGS);
        var medianOp = new MedianEstimator(LearningTestSupport.DIRECT_BINDINGS);

        assertEquals(new Estimate(Optional.empty(), 0L), meanOp.call(new Observations(List.of())));
        assertEquals(new Estimate(Optional.empty(), 0L), medianOp.call(new Observations(List.of())));

        // [10, 12, 8] -> mean 10, median 10
        var fixture = new Observations(List.of(new BigDecimal("10"), new BigDecimal("12"), new BigDecimal("8")));
        assertDecimalEstimate(new BigDecimal("10"), 3L, meanOp.call(fixture));
        assertDecimalEstimate(new BigDecimal("10"), 3L, medianOp.call(fixture));

        // [1, 2] -> 1.5 for both
        var pair = new Observations(List.of(new BigDecimal("1"), new BigDecimal("2")));
        assertDecimalEstimate(new BigDecimal("1.5"), 2L, meanOp.call(pair));
        assertDecimalEstimate(new BigDecimal("1.5"), 2L, medianOp.call(pair));

        // [1, 2, 100] -> mean 103/3 in DECIMAL128, median 2
        var skewed = new Observations(List.of(new BigDecimal("100"), new BigDecimal("1"), new BigDecimal("2")));
        assertDecimalEstimate(
                new BigDecimal("103").divide(new BigDecimal("3"), MathContext.DECIMAL128),
                3L,
                meanOp.call(skewed));
        assertDecimalEstimate(new BigDecimal("2"), 3L, medianOp.call(skewed));

        // [0.1, 0.2] -> 0.15
        var tenths = new Observations(List.of(new BigDecimal("0.1"), new BigDecimal("0.2")));
        assertDecimalEstimate(new BigDecimal("0.15"), 2L, meanOp.call(tenths));
        assertDecimalEstimate(new BigDecimal("0.15"), 2L, medianOp.call(tenths));
    }

    @Test
    void meanAndMedianHandleNegativesDuplicatesScalesAndHalfEvenRounding() throws Exception {
        var meanOp = new MeanEstimator(LearningTestSupport.DIRECT_BINDINGS);
        var medianOp = new MedianEstimator(LearningTestSupport.DIRECT_BINDINGS);

        var mixed = new Observations(List.of(
                new BigDecimal("1.00"),
                new BigDecimal("-5.5"),
                new BigDecimal("0"),
                new BigDecimal("1"),
                new BigDecimal("2.0"),
                new BigDecimal("-5.50")));
        // Sorted: [-5.50, -5.5, 0, 1.00, 1, 2.0] -> median = (0 + 1)/2 = 0.5
        assertDecimalEstimate(new BigDecimal("0.5"), 6L, medianOp.call(mixed));
        // Sum = -7.0, count = 6 -> -7/6 in DECIMAL128
        assertDecimalEstimate(
                new BigDecimal("-7").divide(new BigDecimal("6"), MathContext.DECIMAL128),
                6L,
                meanOp.call(mixed));

        // > 34 digits median rounding (HALF_EVEN)
        String thirtyFiveDigits = "1." + "0".repeat(32) + "25"; // 35 sig digits -> rounds to ...2 (even)
        Estimate roundedOdd = medianOp.call(new Observations(List.of(new BigDecimal(thirtyFiveDigits))));
        assertEquals(0, new BigDecimal("1." + "0".repeat(32) + "2").compareTo(roundedOdd.value().orElseThrow()));

        String thirtyFiveDigitsOddTie = "1." + "0".repeat(32) + "35"; // rounds to ...4 (even)
        Estimate roundedOddUp = medianOp.call(new Observations(List.of(new BigDecimal(thirtyFiveDigitsOddTie))));
        assertEquals(0, new BigDecimal("1." + "0".repeat(32) + "4").compareTo(roundedOddUp.value().orElseThrow()));
    }

    @Test
    void incrementalMeanUpdateMatchesSinglePassMeanAcrossPartitions() throws Exception {
        var meanOp = new MeanEstimator(LearningTestSupport.DIRECT_BINDINGS);
        var updateOp = new MeanStateUpdater(LearningTestSupport.DIRECT_BINDINGS);
        var preparedOp = new PreparedMeanEstimator(LearningTestSupport.DIRECT_BINDINGS);

        // Empty state with non-canonical zero sum "0.00" is valid
        MeanState empty = updateOp.call(new UpdateMeanRequest(
                new MeanState(0L, new BigDecimal("0.00")), List.of()));
        assertEquals(0L, empty.count());
        assertEquals(0, BigDecimal.ZERO.compareTo(empty.sum()));
        assertEquals(new Estimate(Optional.empty(), 0L), preparedOp.call(empty));

        List<BigDecimal> batch1 = List.of(new BigDecimal("10"), new BigDecimal("12"), new BigDecimal("8"));
        List<BigDecimal> batch2 = List.of(new BigDecimal("20"));
        List<BigDecimal> batch3 = List.of(new BigDecimal("-4.25"), new BigDecimal("7.125"));

        MeanState s1 = updateOp.call(new UpdateMeanRequest(empty, batch1));
        assertEquals(3L, s1.count());
        assertEquals(0, new BigDecimal("30").compareTo(s1.sum()));

        MeanState s2 = updateOp.call(new UpdateMeanRequest(s1, batch2));
        assertDecimalEstimate(new BigDecimal("12.5"), 4L, preparedOp.call(s2));

        MeanState s3 = updateOp.call(new UpdateMeanRequest(s2, batch3));
        var combined = new java.util.ArrayList<BigDecimal>();
        combined.addAll(batch1);
        combined.addAll(batch2);
        combined.addAll(batch3);
        Estimate singlePass = meanOp.call(new Observations(combined));
        Estimate prepared = preparedOp.call(s3);
        assertEquals(singlePass.count(), prepared.count());
        assertEquals(0, singlePass.value().orElseThrow().compareTo(prepared.value().orElseThrow()));
    }

    @Test
    void estimationRejectsInvalidInputsAndCountOverflow() {
        var meanOp = new MeanEstimator(LearningTestSupport.DIRECT_BINDINGS);
        var medianOp = new MedianEstimator(LearningTestSupport.DIRECT_BINDINGS);
        var updateOp = new MeanStateUpdater(LearningTestSupport.DIRECT_BINDINGS);
        var preparedOp = new PreparedMeanEstimator(LearningTestSupport.DIRECT_BINDINGS);

        assertThrows(IllegalArgumentException.class, () -> meanOp.call(null));
        assertThrows(IllegalArgumentException.class, () -> medianOp.call(null));
        assertThrows(IllegalArgumentException.class, () -> updateOp.call(null));
        assertThrows(IllegalArgumentException.class, () -> preparedOp.call(null));

        assertThrows(IllegalArgumentException.class, () -> preparedOp.call(new MeanState(-1L, BigDecimal.ZERO)));
        assertThrows(IllegalArgumentException.class, () -> preparedOp.call(new MeanState(0L, new BigDecimal("0.01"))));
        assertThrows(IllegalArgumentException.class, () -> updateOp.call(
                new UpdateMeanRequest(new MeanState(-1L, BigDecimal.ZERO), List.of())));
        assertThrows(IllegalArgumentException.class, () -> updateOp.call(
                new UpdateMeanRequest(new MeanState(0L, BigDecimal.ONE), List.of())));
        assertThrows(ArithmeticException.class, () -> updateOp.call(
                new UpdateMeanRequest(new MeanState(Long.MAX_VALUE, BigDecimal.TEN), List.of(BigDecimal.ONE))));
    }

    private static void assertDecimalEstimate(BigDecimal expectedValue, long expectedCount, Estimate actual) {
        assertEquals(expectedCount, actual.count());
        assertTrue(actual.value().isPresent());
        assertEquals(0, expectedValue.compareTo(actual.value().get()),
                "Expected " + expectedValue + " but got " + actual.value().get());
    }
}
