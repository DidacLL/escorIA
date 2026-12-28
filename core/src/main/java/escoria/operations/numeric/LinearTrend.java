package escoria.operations.numeric;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;

import java.util.List;
import java.util.function.Consumer;

/** Ordinary least-squares regression with an intercept over paired observations. */
@Describe(title = "Linear Trend", advanced = true, value = "Checks whether a sequence of numbers is trending up or down and how steady the trend is.")
public class LinearTrend extends Operation<LinearTrend.Input, LinearTrend.Result> {
    public record Input(List<Double> xs, List<Double> ys) {}
    public record Result(double slope, double intercept, double rSquared) {}

    public LinearTrend(Core core) { super(core); }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.xs() == null || input.ys() == null
                || input.xs().size() != input.ys().size() || input.xs().size() < 2) {
            throw new IllegalArgumentException("At least two paired observations are required.");
        }
        double[] xs = input.xs().stream().mapToDouble(LinearTrend::finite).toArray();
        double[] ys = input.ys().stream().mapToDouble(LinearTrend::finite).toArray();
        double xScale = scale(xs);
        double yScale = scale(ys);
        // Power-of-two scaling avoids overflow in centered products.
        double mx = 0, my = 0, xx = 0, yy = 0, xy = 0;
        for (int i = 0; i < xs.length; i++) {
            double x = xs[i] / xScale;
            double y = ys[i] / yScale;
            double dx = x - mx;
            double dy = y - my;
            mx += dx / (i + 1.0);
            my += dy / (i + 1.0);
            xx += dx * (x - mx);
            yy += dy * (y - my);
            xy += dx * (y - my);
        }
        if (!(xx > 0)) {
            throw new IllegalArgumentException("Regression requires variation in x.");
        }
        double scaledSlope = xy / xx;
        double slope = Math.scalb(scaledSlope, Math.getExponent(yScale) - Math.getExponent(xScale));
        double intercept = Math.fma(-scaledSlope, mx, my) * yScale;
        // A constant response is fitted exactly by the intercept alone.
        double correlation = yy > 0 ? (xy / Math.sqrt(xx)) / Math.sqrt(yy) : 1.0;
        double rSquared = Math.min(1.0, correlation * correlation);
        if (!Double.isFinite(slope) || !Double.isFinite(intercept) || !Double.isFinite(rSquared)) {
            throw new IllegalArgumentException("Regression exceeds finite double range.");
        }
        return new Result(slope, intercept, rSquared);
    }

    private static double finite(Double value) {
        if (value == null || !Double.isFinite(value)) {
            throw new IllegalArgumentException("Observations must be finite.");
        }
        return value;
    }

    private static double scale(double[] values) {
        double max = 0;
        for (double value : values) max = Math.max(max, Math.abs(value));
        return max == 0 ? 1.0 : Math.scalb(1.0, Math.getExponent(max));
    }
}
