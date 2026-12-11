package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.Estimate;
import escoria.callable.learning.MeanState;
import escoria.callable.learning.Observations;
import escoria.callable.learning.UpdateMeanRequest;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Numerical baselines and explicitly retained mean statistics. */
public final class NumericalOperations {
    private NumericalOperations() {}

    private static MeanState update(MeanState previous, List<BigDecimal> added) {
        validate(previous);
        long count = Math.addExact(previous.count(), added.size());
        BigDecimal sum = previous.sum();
        for (var value : added) sum = sum.add(value);
        return new MeanState(count, sum);
    }

    private static void validate(MeanState state) {
        if (state.count() < 0 || (state.count() == 0 && state.sum().signum() != 0)) {
            throw new IllegalArgumentException("Invalid mean state: count must be nonnegative and an empty sum must be zero");
        }
    }

    private static Estimate estimate(MeanState state) {
        validate(state);
        return state.count() == 0 ? new Estimate(Optional.empty(), 0)
                : new Estimate(Optional.of(state.sum().divide(BigDecimal.valueOf(state.count()), MathContext.DECIMAL128)), state.count());
    }

    public static final class Mean extends Operation<Observations, Estimate> {
        public Mean(RuntimeBindings bindings) { super(bindings); }
        @Override protected Estimate execute(Observations input) {
            return estimate(update(new MeanState(0, BigDecimal.ZERO), input.values()));
        }
    }

    public static final class Median extends Operation<Observations, Estimate> {
        public Median(RuntimeBindings bindings) { super(bindings); }
        @Override protected Estimate execute(Observations input) {
            var sorted = new ArrayList<>(input.values());
            int n = sorted.size();
            if (n == 0) return new Estimate(Optional.empty(), 0);
            sorted.sort(BigDecimal::compareTo);
            BigDecimal center = sorted.get(n / 2);
            if (n % 2 == 0) center = center.add(sorted.get(n / 2 - 1)).divide(BigDecimal.TWO);
            return new Estimate(Optional.of(center.round(MathContext.DECIMAL128)), n);
        }
    }

    public static final class UpdateMean extends Operation<UpdateMeanRequest, MeanState> {
        public UpdateMean(RuntimeBindings bindings) { super(bindings); }
        @Override protected MeanState execute(UpdateMeanRequest input) {
            return update(input.previous(), input.added());
        }
    }

    public static final class PreparedMean extends Operation<MeanState, Estimate> {
        public PreparedMean(RuntimeBindings bindings) { super(bindings); }
        @Override protected Estimate execute(MeanState input) { return estimate(input); }
    }
}
