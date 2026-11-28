package escoria.proof.callable.builtins;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.RuntimeBindings;
import escoria.proof.callable.families.CompareWaveform;
import escoria.proof.callable.families.ComparisonPair;
import escoria.proof.callable.families.ComparisonScore;
import escoria.proof.callable.families.Waveform;

public final class PeakCompareWaveform
        extends Operation<ComparisonPair<Waveform>, ComparisonScore>
        implements CompareWaveform {
    public PeakCompareWaveform(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected ComparisonScore execute(ComparisonPair<Waveform> input) {
        double leftPeak = peak(input.left().samples());
        double rightPeak = peak(input.right().samples());
        double max = Math.max(leftPeak, rightPeak);
        double similarity = max == 0.0 ? 1.0 : 1.0 - Math.abs(leftPeak - rightPeak) / max;
        return new ComparisonScore(similarity, "peak-diff:" + leftPeak + "vs" + rightPeak);
    }

    private static double peak(double[] samples) {
        double p = 0.0;
        for (double s : samples) {
            p = Math.max(p, Math.abs(s));
        }
        return p;
    }
}
