package escoria.companion;

import java.util.Locale;
import java.util.Objects;

/**
 * Immutable permanent morphology parameters of an individual Companion creature.
 * <p>
 * Ratios follow the consolidated single-eye proportions: sclera ({@code cx=166, cy=51, r=34})
 * and pupil/iris ({@code cx=156, cy=42, r=13}) inside outer body ({@code cx=180, cy=62, r=53}).
 */
public record CompanionMorphology(
    double radius,
    double scleraRatio,
    double irisRatio,
    double scleraOffsetXRatio,
    double scleraOffsetYRatio,
    double irisOffsetXRatio,
    double irisOffsetYRatio,
    PupilShape pupilShape,
    CompanionPalette palette,
    double unfoldWidth,
    double unfoldHeight
) {
    public static final double DEFAULT_RADIUS = 42.0;
    public static final double DEFAULT_SCLERA_RATIO = 34.0 / 53.0;
    public static final double DEFAULT_IRIS_RATIO = 13.0 / 53.0;
    public static final double DEFAULT_SCLERA_OFFSET_X_RATIO = -14.0 / 53.0;
    public static final double DEFAULT_SCLERA_OFFSET_Y_RATIO = -11.0 / 53.0;
    public static final double DEFAULT_IRIS_OFFSET_X_RATIO = -24.0 / 53.0;
    public static final double DEFAULT_IRIS_OFFSET_Y_RATIO = -20.0 / 53.0;
    public static final double DEFAULT_UNFOLD_WIDTH = 360.0;
    public static final double DEFAULT_UNFOLD_HEIGHT = 300.0;

    public static final CompanionMorphology DEFAULT = new CompanionMorphology(
        DEFAULT_RADIUS,
        DEFAULT_SCLERA_RATIO,
        DEFAULT_IRIS_RATIO,
        DEFAULT_SCLERA_OFFSET_X_RATIO,
        DEFAULT_SCLERA_OFFSET_Y_RATIO,
        DEFAULT_IRIS_OFFSET_X_RATIO,
        DEFAULT_IRIS_OFFSET_Y_RATIO,
        PupilShape.CIRCLE,
        CompanionPalette.MINERAL,
        DEFAULT_UNFOLD_WIDTH,
        DEFAULT_UNFOLD_HEIGHT
    );

    /** Permanent internal pupil/iris geometric motif. */
    public enum PupilShape {
        CIRCLE("Circle"),
        DIAMOND("Diamond"),
        RING("Ring"),
        SLIT("Slit");

        private final String displayName;

        PupilShape(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public static PupilShape fromName(String raw, PupilShape fallback) {
            if (raw == null || raw.isBlank()) {
                return fallback;
            }
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return fallback;
            }
        }
    }

    public CompanionMorphology {
        requirePositiveFinite(radius, "radius");
        requirePositiveFinite(scleraRatio, "scleraRatio");
        requirePositiveFinite(irisRatio, "irisRatio");
        requireFinite(scleraOffsetXRatio, "scleraOffsetXRatio");
        requireFinite(scleraOffsetYRatio, "scleraOffsetYRatio");
        requireFinite(irisOffsetXRatio, "irisOffsetXRatio");
        requireFinite(irisOffsetYRatio, "irisOffsetYRatio");
        Objects.requireNonNull(pupilShape, "pupilShape");
        Objects.requireNonNull(palette, "palette");
        requirePositiveFinite(unfoldWidth, "unfoldWidth");
        requirePositiveFinite(unfoldHeight, "unfoldHeight");
    }

    public double scleraRadius() {
        return radius * scleraRatio;
    }

    public double irisRadius() {
        return radius * irisRatio;
    }

    public double scleraRestOffsetX() {
        return radius * scleraOffsetXRatio;
    }

    public double scleraRestOffsetY() {
        return radius * scleraOffsetYRatio;
    }

    public double irisRestOffsetX() {
        return radius * irisOffsetXRatio;
    }

    public double irisRestOffsetY() {
        return radius * irisOffsetYRatio;
    }

    public CompanionMorphology withRadius(double radius) {
        return new CompanionMorphology(
            radius,
            scleraRatio,
            irisRatio,
            scleraOffsetXRatio,
            scleraOffsetYRatio,
            irisOffsetXRatio,
            irisOffsetYRatio,
            pupilShape,
            palette,
            unfoldWidth,
            unfoldHeight
        );
    }

    public CompanionMorphology withPupilShape(PupilShape pupilShape) {
        return new CompanionMorphology(
            radius,
            scleraRatio,
            irisRatio,
            scleraOffsetXRatio,
            scleraOffsetYRatio,
            irisOffsetXRatio,
            irisOffsetYRatio,
            pupilShape,
            palette,
            unfoldWidth,
            unfoldHeight
        );
    }

    public CompanionMorphology withPalette(CompanionPalette palette) {
        return new CompanionMorphology(
            radius,
            scleraRatio,
            irisRatio,
            scleraOffsetXRatio,
            scleraOffsetYRatio,
            irisOffsetXRatio,
            irisOffsetYRatio,
            pupilShape,
            palette,
            unfoldWidth,
            unfoldHeight
        );
    }

    public CompanionMorphology withUnfoldSize(double unfoldWidth, double unfoldHeight) {
        return new CompanionMorphology(
            radius,
            scleraRatio,
            irisRatio,
            scleraOffsetXRatio,
            scleraOffsetYRatio,
            irisOffsetXRatio,
            irisOffsetYRatio,
            pupilShape,
            palette,
            unfoldWidth,
            unfoldHeight
        );
    }

    public CompanionMorphology withSclera(double scleraRatio, double scleraOffsetXRatio, double scleraOffsetYRatio) {
        return new CompanionMorphology(
            radius,
            scleraRatio,
            irisRatio,
            scleraOffsetXRatio,
            scleraOffsetYRatio,
            irisOffsetXRatio,
            irisOffsetYRatio,
            pupilShape,
            palette,
            unfoldWidth,
            unfoldHeight
        );
    }

    public CompanionMorphology withIris(double irisRatio, double irisOffsetXRatio, double irisOffsetYRatio) {
        return new CompanionMorphology(
            radius,
            scleraRatio,
            irisRatio,
            scleraOffsetXRatio,
            scleraOffsetYRatio,
            irisOffsetXRatio,
            irisOffsetYRatio,
            pupilShape,
            palette,
            unfoldWidth,
            unfoldHeight
        );
    }

    private static void requirePositiveFinite(double value, String name) {
        if (!Double.isFinite(value) || value <= 0.0) {
            throw new IllegalArgumentException(name + " must be finite and > 0, got " + value);
        }
    }

    private static void requireFinite(double value, String name) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite, got " + value);
        }
    }
}
