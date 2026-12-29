package escoria.companion;

import javafx.scene.paint.Color;

/**
 * Immutable permanent morphology parameters of an individual Companion creature:
 * three independently configurable shapes, sizes, colours, and two-tone shadow registration.
 */
public record CompanionMorphology(
    CompanionShape bodyShape,
    CompanionShape eyeShape,
    CompanionShape pupilShape,
    String bodyColorHex,
    String eyeColorHex,
    String pupilColorHex,
    double bodyScale,
    double eyeScale,
    double pupilScale,
    double shadowOffsetX,
    double shadowOffsetY,
    boolean automaticShadow,
    String customShadowDarkHex,
    String customShadowLightHex
) {
    public static final double BASE_RADIUS = 42.0;

    public static final double DEFAULT_BODY_SCALE = 1.0;
    public static final double DEFAULT_EYE_SCALE = 34.0 / 53.0;
    public static final double DEFAULT_PUPIL_SCALE = 13.0 / 53.0;
    public static final double DEFAULT_SHADOW_OFFSET_X = 0.06;
    public static final double DEFAULT_SHADOW_OFFSET_Y = 0.04;

    public static final double MIN_BODY_SCALE = 0.55;
    public static final double MAX_BODY_SCALE = 1.8;
    public static final double MIN_EYE_SCALE = 0.30;
    public static final double MAX_EYE_SCALE = 0.95;
    public static final double MIN_PUPIL_SCALE = 0.10;
    public static final double MAX_PUPIL_SCALE = 0.55;
    public static final double MIN_SHADOW_OFFSET = -0.25;
    public static final double MAX_SHADOW_OFFSET = 0.25;

    public static final CompanionMorphology DEFAULT = new CompanionMorphology(
        CompanionShape.CIRCLE,
        CompanionShape.CIRCLE,
        CompanionShape.CIRCLE,
        CompanionColors.DEFAULT_BODY_HEX,
        CompanionColors.DEFAULT_EYE_HEX,
        CompanionColors.DEFAULT_PUPIL_HEX,
        DEFAULT_BODY_SCALE,
        DEFAULT_EYE_SCALE,
        DEFAULT_PUPIL_SCALE,
        DEFAULT_SHADOW_OFFSET_X,
        DEFAULT_SHADOW_OFFSET_Y,
        true,
        null,
        null
    );

    public CompanionMorphology {
        bodyShape = bodyShape != null ? bodyShape : CompanionShape.CIRCLE;
        eyeShape = eyeShape != null ? eyeShape : CompanionShape.CIRCLE;
        pupilShape = pupilShape != null ? pupilShape : CompanionShape.CIRCLE;
        bodyColorHex = CompanionColors.normalizeHex(bodyColorHex, CompanionColors.DEFAULT_BODY_HEX);
        eyeColorHex = CompanionColors.normalizeHex(eyeColorHex, CompanionColors.DEFAULT_EYE_HEX);
        pupilColorHex = CompanionColors.normalizeHex(pupilColorHex, CompanionColors.DEFAULT_PUPIL_HEX);
        bodyScale = clamp(bodyScale, MIN_BODY_SCALE, MAX_BODY_SCALE, DEFAULT_BODY_SCALE);
        eyeScale = clamp(eyeScale, MIN_EYE_SCALE, MAX_EYE_SCALE, DEFAULT_EYE_SCALE);
        pupilScale = clamp(pupilScale, MIN_PUPIL_SCALE, MAX_PUPIL_SCALE, DEFAULT_PUPIL_SCALE);
        shadowOffsetX = clamp(shadowOffsetX, MIN_SHADOW_OFFSET, MAX_SHADOW_OFFSET, DEFAULT_SHADOW_OFFSET_X);
        shadowOffsetY = clamp(shadowOffsetY, MIN_SHADOW_OFFSET, MAX_SHADOW_OFFSET, DEFAULT_SHADOW_OFFSET_Y);
        if (automaticShadow) {
            customShadowDarkHex = null;
            customShadowLightHex = null;
        } else {
            CompanionColors.ShadowTones autoTones = CompanionColors.decomposeBody(bodyColorHex);
            customShadowDarkHex = CompanionColors.normalizeHex(customShadowDarkHex, autoTones.darkHex());
            customShadowLightHex = CompanionColors.normalizeHex(customShadowLightHex, autoTones.lightHex());
        }
    }

    /** Effective outer body radius in logical pixels. */
    public double radius() {
        return BASE_RADIUS * bodyScale;
    }

    public Color bodyColor() {
        return CompanionColors.parseColor(bodyColorHex, CompanionColors.DEFAULT_BODY_HEX);
    }

    public Color eyeColor() {
        return CompanionColors.parseColor(eyeColorHex, CompanionColors.DEFAULT_EYE_HEX);
    }

    public Color pupilColor() {
        return CompanionColors.parseColor(pupilColorHex, CompanionColors.DEFAULT_PUPIL_HEX);
    }

    public String effectiveShadowDarkHex() {
        if (automaticShadow) {
            return CompanionColors.decomposeBody(bodyColorHex).darkHex();
        }
        return customShadowDarkHex;
    }

    public String effectiveShadowLightHex() {
        if (automaticShadow) {
            return CompanionColors.decomposeBody(bodyColorHex).lightHex();
        }
        return customShadowLightHex;
    }

    public Color effectiveShadowDarkColor() {
        return CompanionColors.parseColor(effectiveShadowDarkHex(), CompanionColors.DEFAULT_BODY_HEX);
    }

    public Color effectiveShadowLightColor() {
        return CompanionColors.parseColor(effectiveShadowLightHex(), CompanionColors.DEFAULT_BODY_HEX);
    }

    public String contrastInkHex() {
        return CompanionColors.contrastInkHex(bodyColorHex);
    }

    public Color contrastInkColor() {
        return CompanionColors.contrastInkColor(bodyColorHex);
    }

    public CompanionMorphology withBodyShape(CompanionShape bodyShape) {
        return new CompanionMorphology(
            bodyShape,
            eyeShape,
            pupilShape,
            bodyColorHex,
            eyeColorHex,
            pupilColorHex,
            bodyScale,
            eyeScale,
            pupilScale,
            shadowOffsetX,
            shadowOffsetY,
            automaticShadow,
            customShadowDarkHex,
            customShadowLightHex
        );
    }

    public CompanionMorphology withEyeShape(CompanionShape eyeShape) {
        return new CompanionMorphology(
            bodyShape,
            eyeShape,
            pupilShape,
            bodyColorHex,
            eyeColorHex,
            pupilColorHex,
            bodyScale,
            eyeScale,
            pupilScale,
            shadowOffsetX,
            shadowOffsetY,
            automaticShadow,
            customShadowDarkHex,
            customShadowLightHex
        );
    }

    public CompanionMorphology withPupilShape(CompanionShape pupilShape) {
        return new CompanionMorphology(
            bodyShape,
            eyeShape,
            pupilShape,
            bodyColorHex,
            eyeColorHex,
            pupilColorHex,
            bodyScale,
            eyeScale,
            pupilScale,
            shadowOffsetX,
            shadowOffsetY,
            automaticShadow,
            customShadowDarkHex,
            customShadowLightHex
        );
    }

    public CompanionMorphology withBodyColor(String bodyColorHex) {
        return new CompanionMorphology(
            bodyShape,
            eyeShape,
            pupilShape,
            bodyColorHex,
            eyeColorHex,
            pupilColorHex,
            bodyScale,
            eyeScale,
            pupilScale,
            shadowOffsetX,
            shadowOffsetY,
            automaticShadow,
            customShadowDarkHex,
            customShadowLightHex
        );
    }

    public CompanionMorphology withEyeColor(String eyeColorHex) {
        return new CompanionMorphology(
            bodyShape,
            eyeShape,
            pupilShape,
            bodyColorHex,
            eyeColorHex,
            pupilColorHex,
            bodyScale,
            eyeScale,
            pupilScale,
            shadowOffsetX,
            shadowOffsetY,
            automaticShadow,
            customShadowDarkHex,
            customShadowLightHex
        );
    }

    public CompanionMorphology withPupilColor(String pupilColorHex) {
        return new CompanionMorphology(
            bodyShape,
            eyeShape,
            pupilShape,
            bodyColorHex,
            eyeColorHex,
            pupilColorHex,
            bodyScale,
            eyeScale,
            pupilScale,
            shadowOffsetX,
            shadowOffsetY,
            automaticShadow,
            customShadowDarkHex,
            customShadowLightHex
        );
    }

    public CompanionMorphology withBodyScale(double bodyScale) {
        return new CompanionMorphology(
            bodyShape,
            eyeShape,
            pupilShape,
            bodyColorHex,
            eyeColorHex,
            pupilColorHex,
            bodyScale,
            eyeScale,
            pupilScale,
            shadowOffsetX,
            shadowOffsetY,
            automaticShadow,
            customShadowDarkHex,
            customShadowLightHex
        );
    }

    public CompanionMorphology withEyeScale(double eyeScale) {
        return new CompanionMorphology(
            bodyShape,
            eyeShape,
            pupilShape,
            bodyColorHex,
            eyeColorHex,
            pupilColorHex,
            bodyScale,
            eyeScale,
            pupilScale,
            shadowOffsetX,
            shadowOffsetY,
            automaticShadow,
            customShadowDarkHex,
            customShadowLightHex
        );
    }

    public CompanionMorphology withPupilScale(double pupilScale) {
        return new CompanionMorphology(
            bodyShape,
            eyeShape,
            pupilShape,
            bodyColorHex,
            eyeColorHex,
            pupilColorHex,
            bodyScale,
            eyeScale,
            pupilScale,
            shadowOffsetX,
            shadowOffsetY,
            automaticShadow,
            customShadowDarkHex,
            customShadowLightHex
        );
    }

    public CompanionMorphology withShadowOffset(double shadowOffsetX, double shadowOffsetY) {
        return new CompanionMorphology(
            bodyShape,
            eyeShape,
            pupilShape,
            bodyColorHex,
            eyeColorHex,
            pupilColorHex,
            bodyScale,
            eyeScale,
            pupilScale,
            shadowOffsetX,
            shadowOffsetY,
            automaticShadow,
            customShadowDarkHex,
            customShadowLightHex
        );
    }

    public CompanionMorphology withAutomaticShadow(boolean automaticShadow) {
        return new CompanionMorphology(
            bodyShape,
            eyeShape,
            pupilShape,
            bodyColorHex,
            eyeColorHex,
            pupilColorHex,
            bodyScale,
            eyeScale,
            pupilScale,
            shadowOffsetX,
            shadowOffsetY,
            automaticShadow,
            customShadowDarkHex,
            customShadowLightHex
        );
    }

    public CompanionMorphology withCustomShadowColors(String darkHex, String lightHex) {
        return new CompanionMorphology(
            bodyShape,
            eyeShape,
            pupilShape,
            bodyColorHex,
            eyeColorHex,
            pupilColorHex,
            bodyScale,
            eyeScale,
            pupilScale,
            shadowOffsetX,
            shadowOffsetY,
            false,
            darkHex,
            lightHex
        );
    }

    private static double clamp(double value, double min, double max, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }
}
