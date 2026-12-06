package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.Estimate;
import escoria.callable.learning.Observations;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class MedianEstimator extends Operation<Observations, Estimate> {
    private static final BigDecimal TWO = BigDecimal.valueOf(2L);

    MedianEstimator(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected Estimate execute(Observations input) {
        if (input == null) {
            throw new IllegalArgumentException("Observations must not be null");
        }
        List<BigDecimal> values = input.values();
        if (values.isEmpty()) {
            return new Estimate(Optional.empty(), 0L);
        }
        List<BigDecimal> sorted = new ArrayList<>(values.size());
        for (BigDecimal value : values) {
            if (value == null) {
                throw new IllegalArgumentException("Observation value must not be null");
            }
            sorted.add(value);
        }
        sorted.sort(BigDecimal::compareTo);
        int n = sorted.size();
        BigDecimal median;
        if ((n & 1) == 1) {
            median = sorted.get(n / 2).round(MathContext.DECIMAL128);
        } else {
            BigDecimal lower = sorted.get(n / 2 - 1);
            BigDecimal upper = sorted.get(n / 2);
            median = lower.add(upper).divide(TWO).round(MathContext.DECIMAL128);
        }
        return new Estimate(Optional.of(median), n);
    }
}
