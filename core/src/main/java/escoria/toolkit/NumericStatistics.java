package escoria.toolkit;

import java.util.Arrays;
import java.util.List;

/** Shared population statistics for cold analysis and retained baselines. */
public final class NumericStatistics {
    private NumericStatistics() {}

    public record Summary(long count, double min, double max, double mean,
                          double stdDev, double median, double q1, double q3, double mad) {}

    public static Summary summarize(List<Double> values) {
        if (values == null) throw new IllegalArgumentException("Observations are required.");
        if (values.isEmpty()) throw new IllegalArgumentException("Empty observations.");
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
            throw new IllegalArgumentException("Statistics exceed finite double range.");
        }
        return new Summary(sorted.length, sorted[0], sorted[sorted.length - 1],
                mean, stdDev, median, q1, q3, mad);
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
