package escoria.core.learning;

import escoria.callable.learning.Estimate;
import escoria.callable.learning.MeanState;
import escoria.callable.learning.Observations;
import escoria.callable.learning.UpdateMeanRequest;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Optional;

public final class Estimates {
    private static final MathContext PRECISION = MathContext.DECIMAL128;

    private Estimates() {}

    public static Estimate mean(Observations input) {
        return prepared(update(new UpdateMeanRequest(new MeanState(0, BigDecimal.ZERO), input.values())));
    }

    public static Estimate median(Observations input) {
        var values = new ArrayList<>(input.values());
        if (values.isEmpty()) return new Estimate(Optional.empty(), 0);
        values.sort(BigDecimal::compareTo);
        int middle = values.size() / 2;
        BigDecimal value = values.get(middle);
        if (values.size() % 2 == 0) value = value.add(values.get(middle - 1)).divide(BigDecimal.TWO);
        return new Estimate(Optional.of(value.round(PRECISION)), values.size());
    }

    public static MeanState update(UpdateMeanRequest input) {
        MeanState previous = input.previous();
        validate(previous);
        if (input.added().isEmpty()) return previous;
        long count = Math.addExact(previous.count(), input.added().size());
        BigDecimal sum = previous.sum();
        for (BigDecimal observation : input.added()) sum = sum.add(observation);
        return new MeanState(count, sum);
    }

    public static Estimate prepared(MeanState state) {
        validate(state);
        if (state.count() == 0) return new Estimate(Optional.empty(), 0);
        return new Estimate(Optional.of(state.sum().divide(BigDecimal.valueOf(state.count()), PRECISION)),
                state.count());
    }

    private static void validate(MeanState state) {
        if (state.count() < 0 || state.count() == 0 && state.sum().signum() != 0) {
            throw new IllegalArgumentException("Expected a nonnegative mean count with zero sum for an empty sample");
        }
    }
}
