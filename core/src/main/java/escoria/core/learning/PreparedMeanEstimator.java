package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.Estimate;
import escoria.callable.learning.MeanState;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Optional;

final class PreparedMeanEstimator extends Operation<MeanState, Estimate> {
    PreparedMeanEstimator(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected Estimate execute(MeanState input) {
        MeanStateUpdater.validateState(input);
        if (input.count() == 0L) {
            return new Estimate(Optional.empty(), 0L);
        }
        BigDecimal mean = input.sum().divide(BigDecimal.valueOf(input.count()), MathContext.DECIMAL128);
        return new Estimate(Optional.of(mean), input.count());
    }
}
