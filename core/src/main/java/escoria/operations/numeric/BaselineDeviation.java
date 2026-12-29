package escoria.operations.numeric;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Consumer;

/** Compares an observation against a retained baseline without updating it. */
@Describe(title = "Baseline Deviation", advanced = true, value = "Measures how far a new number deviates from a previously saved baseline of normal values.")
public class BaselineDeviation extends Operation<BaselineDeviation.Input, BaselineDeviation.Result> {
    @Describe("Named numeric baseline and new observation to test for deviation.")
    public record Input(
        @Describe("Name of the stored numeric baseline.") String baselineName,
        @Describe("New numeric observation to evaluate.") double value
    ) {}
    public record Result(double zScore, double modifiedZScore, boolean outsideIqr,
                         double baselineMean, double baselineMedian) {}

    public BaselineDeviation(Core core) { super(core); }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || !Double.isFinite(input.value())) {
            throw new IllegalArgumentException("A finite observation is required.");
        }
        try {
            var baseline = ComputationalStateStore.forApplicationRoot(core.getRoot()).load(NumericBaselineFit.KIND,
                    input.baselineName(), NumericBaselineFit.METADATA, NumericBaselineFit.Baseline.class);
            var summary = baseline.summary();
            double value = input.value();
            double z = standardized(value, summary.mean(), summary.stdDev(), 1.0);
            double modifiedZ = standardized(value, summary.median(), summary.mad(), 0.6744897501960817);
            // Tukey's inner fences, expressed as distances to avoid overflowing the fences.
            boolean outside = (value < baseline.q1()
                    && (value / 1.5 - baseline.q1() / 1.5) < -summary.iqr())
                    || (value > baseline.q3()
                    && (value / 1.5 - baseline.q3() / 1.5) > summary.iqr());
            return new Result(z, modifiedZ, outside, summary.mean(), summary.median());
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot read numeric baseline " + input.baselineName(), failure);
        }
    }

    private static double standardized(double value, double center, double spread, double factor) {
        // Zero spread has no finite standardized deviation except at the center.
        if (spread == 0.0) {
            if (value == center) return 0.0;
            throw new IllegalArgumentException("Standardized deviation is undefined for zero spread.");
        }
        double difference = value - center;
        double score = Double.isFinite(difference)
                ? (difference * factor) / spread
                : ((value * 0.5 - center * 0.5) * factor / spread) * 2.0;
        if (!Double.isFinite(score)) {
            throw new IllegalArgumentException("Standardized deviation exceeds finite double range.");
        }
        return score;
    }
}
