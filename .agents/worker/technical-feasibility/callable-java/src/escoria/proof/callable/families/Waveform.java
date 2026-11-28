package escoria.proof.callable.families;

import java.util.Arrays;

public record Waveform(double[] samples) {
    @Override
    public String toString() {
        return "Waveform" + Arrays.toString(samples);
    }
}
