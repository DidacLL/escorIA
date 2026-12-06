package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.MeanState;
import escoria.callable.learning.UpdateMeanRequest;

import java.math.BigDecimal;

final class MeanStateUpdater extends Operation<UpdateMeanRequest, MeanState> {
    MeanStateUpdater(RuntimeBindings bindings) {
        super(bindings);
    }

    static void validateState(MeanState state) {
        if (state == null) {
            throw new IllegalArgumentException("MeanState must not be null");
        }
        if (state.count() < 0L) {
            throw new IllegalArgumentException("MeanState count must not be negative: " + state.count());
        }
        if (state.count() == 0L && state.sum().compareTo(BigDecimal.ZERO) != 0) {
            throw new IllegalArgumentException(
                    "Empty MeanState (count == 0) must have sum equal to zero: " + state.sum());
        }
    }

    @Override
    protected MeanState execute(UpdateMeanRequest input) {
        if (input == null) {
            throw new IllegalArgumentException("UpdateMeanRequest must not be null");
        }
        MeanState previous = input.previous();
        validateState(previous);

        long count = previous.count();
        BigDecimal sum = previous.sum();
        for (BigDecimal value : input.added()) {
            if (value == null) {
                throw new IllegalArgumentException("Added observation must not be null");
            }
            count = Math.addExact(count, 1L);
            sum = sum.add(value);
        }
        return new MeanState(count, sum);
    }
}
