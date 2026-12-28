package escoria.operations.numeric;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.toolkit.ComputationalStateStore;
import escoria.toolkit.NumericStatistics;

import java.io.IOException;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Retains observations and their statistical baseline for subsequent deviation checks. */
@Describe(title = "Fit Numeric Baseline", advanced = true, value = "Summarizes a history of normal values and saves it so future numbers can be checked for anomalies.")
public class NumericBaselineFit extends Operation<NumericBaselineFit.Input, NumericBaselineFit.BaselineSummary> {
    @Describe("Baseline name, numeric observations, and whether to append to existing observations.")
    public record Input(
        @Describe("Unique name for the stored numeric baseline.") String baselineName,
        @Describe("Numeric observations to summarize.") List<Double> values,
        @Describe("When true, appends to an existing baseline instead of replacing it.") boolean append
    ) {}
    public record BaselineSummary(String name, long count, double mean, double stdDev,
                                  double median, double iqr, double mad) implements Serializable {}
    public record Baseline(List<Double> values, BaselineSummary summary, double q1, double q3) implements Serializable {}

    public static final String KIND = "numeric-baseline";
    public static final ComputationalStateStore.Metadata METADATA =
            new ComputationalStateStore.Metadata("numeric-baseline-v1", null, null);

    public NumericBaselineFit(Core core) { super(core); }

    @Override
    protected BaselineSummary execute(Input input, Consumer<BaselineSummary> output) {
        if (input == null || input.values() == null) {
            throw new IllegalArgumentException("Baseline observations are required.");
        }
        var store = ComputationalStateStore.forApplicationRoot(core.getRoot());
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
            var stats = NumericStatistics.summarize(values);
            var summary = new BaselineSummary(input.baselineName(), stats.count(), stats.mean(),
                    stats.stdDev(), stats.median(), stats.q3() - stats.q1(), stats.mad());
            store.save(KIND, input.baselineName(), METADATA,
                    new Baseline(values, summary, stats.q1(), stats.q3()));
            return summary;
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot retain numeric baseline " + input.baselineName(), failure);
        }
    }

}
