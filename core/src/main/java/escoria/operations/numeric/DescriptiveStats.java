package escoria.operations.numeric;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.toolkit.NumericStatistics;

import java.util.List;
import java.util.function.Consumer;

/** Descriptive population statistics for a supplied collection of observations. */
@Describe(title = "Descriptive Statistics", value = "Computes count, mean, standard deviation, min, max, median, quartiles, IQR, and MAD for a list of numbers.")
public class DescriptiveStats extends Operation<DescriptiveStats.Input, DescriptiveStats.Result> {
    @Describe("Finite numeric observations to summarize.")
    public record Input(@Describe("List of finite numeric values.") List<Double> values) {}
    public record Result(long count, double min, double max, double mean, double variance,
                         double stdDev, double median, double q1, double q3, double mad) {}

    public DescriptiveStats(Core core) { super(core); }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null) throw new IllegalArgumentException("Observations are required.");
        var stats = NumericStatistics.summarize(input.values());
        double variance = stats.stdDev() * stats.stdDev();
        if (!Double.isFinite(variance)) {
            throw new IllegalArgumentException("Variance exceeds finite double range.");
        }
        return new Result(stats.count(), stats.min(), stats.max(), stats.mean(), variance,
                stats.stdDev(), stats.median(), stats.q1(), stats.q3(), stats.mad());
    }
}
