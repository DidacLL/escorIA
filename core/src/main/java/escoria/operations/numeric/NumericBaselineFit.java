package escoria.operations.numeric;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/** Retains observations and their statistical baseline for subsequent deviation checks. */
public class NumericBaselineFit extends Operation<NumericBaselineFit.Input, NumericBaselineFit.BaselineSummary> {
    public record Input(String baselineName, List<Double> values, boolean append) {}
    public record BaselineSummary(String name, long count, double mean, double stdDev,
                                  double median, double iqr, double mad) {}
    public record Baseline(List<Double> values, BaselineSummary summary, double q1, double q3) {}

    public static final String KIND = "numeric-baseline";
    public static final ComputationalStateStore.Metadata METADATA =
            new ComputationalStateStore.Metadata("numeric-baseline-v1", null, null);

    public NumericBaselineFit(Core core) { super(core); }

    @Override
    public BaselineSummary execute(Input input, Consumer<BaselineSummary> output) {
        if (input == null || input.values() == null) {
            throw new IllegalArgumentException("Baseline observations are required.");
        }
        var store = new ComputationalStateStore();
        try {
            var values = new ArrayList<Double>();
            if (input.append()) {
                try {
                    values.addAll(store.load(KIND, input.baselineName(), METADATA, Baseline.class).values());
                } catch (NoSuchFileException missing) {
                    // The first append initializes a baseline.
                }
            }
            values.addAll(input.values());
            if (values.isEmpty()) throw new IllegalArgumentException("Empty baseline.");
            double scale = 0.0;
            for (Double value : values) {
                if (value == null || !Double.isFinite(value)) {
                    throw new IllegalArgumentException("Observations must be finite numbers.");
                }
                scale = Math.max(scale, Math.abs(value));
            }
            double[] sorted = values.stream().mapToDouble(Double::doubleValue).sorted().toArray();
            // Scale before accumulation to avoid overflow in squared deviations.
            double mean = 0.0;
            double m2 = 0.0;
            if (scale != 0.0) {
                int count = 0;
                for (double value : sorted) {
                    double x = value / scale;
                    double delta = x - mean;
                    mean += delta / ++count;
                    m2 += delta * (x - mean);
                }
            }
            double stdDev = Math.sqrt(Math.max(0.0, m2 / sorted.length)) * scale;
            mean *= scale;
            double median = quantile(sorted, 0.5);
            double q1 = quantile(sorted, 0.25);
            double q3 = quantile(sorted, 0.75);
            double[] deviations = new double[sorted.length];
            for (int i = 0; i < sorted.length; i++) {
                deviations[i] = Math.abs(sorted[i] - median);
            }
            Arrays.sort(deviations);
            double mad = quantile(deviations, 0.5);
            double iqr = q3 - q1;
            if (!Double.isFinite(mean) || !Double.isFinite(stdDev)
                    || !Double.isFinite(iqr) || !Double.isFinite(mad)) {
                throw new IllegalArgumentException("Baseline statistics exceed finite double range.");
            }
            var summary = new BaselineSummary(input.baselineName(), sorted.length, mean,
                    stdDev, median, iqr, mad);
            store.save(KIND, input.baselineName(), METADATA,
                    new Baseline(values, summary, q1, q3));
            return summary;
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot retain numeric baseline " + input.baselineName(), failure);
        }
    }

    /** Linear interpolation at index (n - 1) * p (type 7 quantiles). */
    private static double quantile(double[] sorted, double p) {
        double index = (sorted.length - 1) * p;
        int lower = (int) index;
        double fraction = index - lower;
        if (fraction == 0.0) return sorted[lower];
        return sorted[lower] * (1.0 - fraction) + sorted[lower + 1] * fraction;
    }
}
