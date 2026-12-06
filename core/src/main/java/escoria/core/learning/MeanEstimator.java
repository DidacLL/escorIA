package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.Estimate;
import escoria.callable.learning.Observations;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import java.util.Optional;

final class MeanEstimator extends Operation<Observations, Estimate> {
    MeanEstimator(RuntimeBindings bindings) {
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
        long count = 0L;
        BigDecimal sum = BigDecimal.ZERO;
        for (BigDecimal value : values) {
            if (value == null) {
                throw new IllegalArgumentException("Observation value must not be null");
            }
            count = Math.addExact(count, 1L);
            sum = sum.add(value);
        }
        BigDecimal mean = sum.divide(BigDecimal.valueOf(count), MathContext.DECIMAL128);
        return new Estimate(Optional.of(mean), count);
    }
}
