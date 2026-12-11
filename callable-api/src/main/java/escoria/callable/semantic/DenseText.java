package escoria.callable.semantic;

import java.util.Arrays;
import java.util.Objects;

public record DenseText(E5Role role, float[] values, String encoding) {
    public DenseText {
        Objects.requireNonNull(role, "role");
        if (encoding == null) encoding = "";
        values = values.clone();
        if (values.length != 384) {
            throw new IllegalArgumentException("Expected 384 E5 vector components");
        }
        double squaredNorm = 0;
        for (float value : values) {
            squaredNorm += (double) value * value;
        }
        if (!Double.isFinite(squaredNorm) || Math.abs(Math.sqrt(squaredNorm) - 1) > 1e-4) {
            throw new IllegalArgumentException("Expected a finite unit vector");
        }
    }

    public DenseText(E5Role role, float[] values) {
        this(role, values, "");
    }

    @Override
    public float[] values() {
        return values.clone();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DenseText vector
                && role == vector.role && encoding.equals(vector.encoding) && Arrays.equals(values, vector.values);
    }

    @Override
    public int hashCode() {
        return 31 * Objects.hash(role, encoding) + Arrays.hashCode(values);
    }
}
