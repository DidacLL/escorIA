package escoria.companion;

import escoria.companion.CompanionColors.ShadowTones;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompanionMorphologyTest {

    @Test
    void colorsDecomposeBodyAndSelectContrastInk() {
        ShadowTones tones = CompanionColors.decomposeBody("#DDD8C4");
        assertTrue(tones.darkHex().matches("^#[0-9A-F]{6}$"));
        assertTrue(tones.lightHex().matches("^#[0-9A-F]{6}$"));
        assertNotEquals(tones.darkHex(), tones.lightHex());
        assertTrue(relativeLuminance(tones.darkHex()) < relativeLuminance("#DDD8C4"));
        assertTrue(relativeLuminance(tones.lightHex()) > relativeLuminance("#DDD8C4"));

        assertEquals("#151918", CompanionColors.contrastInkHex("#DDD8C4"));
        assertEquals("#FFFFFF", CompanionColors.contrastInkHex("#303736"));
        assertEquals("#DDD8C4", CompanionColors.normalizeHex("not-hex", "#DDD8C4"));
    }

    @Test
    void morphologyDefaultsClampsShadowsAndFluentBuilders() {
        CompanionMorphology def = CompanionMorphology.DEFAULT;
        assertEquals(CompanionShape.CIRCLE, def.bodyShape());
        assertEquals(CompanionShape.CIRCLE, def.eyeShape());
        assertEquals(CompanionShape.CIRCLE, def.pupilShape());
        assertEquals("#DDD8C4", def.bodyColorHex());
        assertEquals("#303736", def.eyeColorHex());
        assertEquals("#CB795B", def.pupilColorHex());
        assertEquals(1.0, def.bodyScale(), 1e-9);
        assertEquals(34.0 / 53.0, def.eyeScale(), 1e-9);
        assertEquals(13.0 / 53.0, def.pupilScale(), 1e-9);
        assertEquals(0.06, def.shadowOffsetX(), 1e-9);
        assertEquals(0.04, def.shadowOffsetY(), 1e-9);
        assertTrue(def.automaticShadow());
        assertNull(def.customShadowDarkHex());
        assertNull(def.customShadowLightHex());

        CompanionMorphology clampedLow = new CompanionMorphology(
            null, null, null, null, null, null,
            0.1, 0.05, 0.01, -0.9, -0.9, true, "#111111", "#EEEEEE"
        );
        assertEquals(CompanionMorphology.MIN_BODY_SCALE, clampedLow.bodyScale(), 1e-9);
        assertEquals(CompanionMorphology.MIN_EYE_SCALE, clampedLow.eyeScale(), 1e-9);
        assertEquals(CompanionMorphology.MIN_PUPIL_SCALE, clampedLow.pupilScale(), 1e-9);
        assertEquals(CompanionMorphology.MIN_SHADOW_OFFSET, clampedLow.shadowOffsetX(), 1e-9);
        assertEquals(CompanionMorphology.MIN_SHADOW_OFFSET, clampedLow.shadowOffsetY(), 1e-9);
        assertNull(clampedLow.customShadowDarkHex());
        assertNull(clampedLow.customShadowLightHex());

        CompanionMorphology clampedHigh = def
            .withBodyScale(5.0)
            .withEyeScale(5.0)
            .withPupilScale(5.0)
            .withShadowOffset(0.9, 0.9);
        assertEquals(CompanionMorphology.MAX_BODY_SCALE, clampedHigh.bodyScale(), 1e-9);
        assertEquals(CompanionMorphology.MAX_EYE_SCALE, clampedHigh.eyeScale(), 1e-9);
        assertEquals(CompanionMorphology.MAX_PUPIL_SCALE, clampedHigh.pupilScale(), 1e-9);
        assertEquals(CompanionMorphology.MAX_SHADOW_OFFSET, clampedHigh.shadowOffsetX(), 1e-9);
        assertEquals(CompanionMorphology.MAX_SHADOW_OFFSET, clampedHigh.shadowOffsetY(), 1e-9);

        CompanionMorphology nanFallback = def.withBodyScale(Double.NaN).withShadowOffset(Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY);
        assertEquals(CompanionMorphology.DEFAULT_BODY_SCALE, nanFallback.bodyScale(), 1e-9);
        assertEquals(CompanionMorphology.DEFAULT_SHADOW_OFFSET_X, nanFallback.shadowOffsetX(), 1e-9);
        assertEquals(CompanionMorphology.DEFAULT_SHADOW_OFFSET_Y, nanFallback.shadowOffsetY(), 1e-9);

        ShadowTones auto = CompanionColors.decomposeBody("#A7B7A7");
        CompanionMorphology custom = def
            .withBodyShape(CompanionShape.HEX)
            .withEyeShape(CompanionShape.DIAMOND)
            .withPupilShape(CompanionShape.SQUARE)
            .withBodyColor("#A7B7A7")
            .withEyeColor("#112233")
            .withPupilColor("#445566")
            .withCustomShadowColors("#102030", "#DCE8DC");
        assertEquals(CompanionShape.HEX, custom.bodyShape());
        assertEquals(CompanionShape.DIAMOND, custom.eyeShape());
        assertEquals(CompanionShape.SQUARE, custom.pupilShape());
        assertEquals("#A7B7A7", custom.bodyColorHex());
        assertEquals("#112233", custom.eyeColorHex());
        assertEquals("#445566", custom.pupilColorHex());
        assertFalse(custom.automaticShadow());
        assertEquals("#102030", custom.effectiveShadowDarkHex());
        assertEquals("#DCE8DC", custom.effectiveShadowLightHex());

        CompanionMorphology backToAuto = custom.withAutomaticShadow(true);
        assertTrue(backToAuto.automaticShadow());
        assertNull(backToAuto.customShadowDarkHex());
        assertEquals(auto.darkHex(), backToAuto.effectiveShadowDarkHex());
        assertEquals(auto.lightHex(), backToAuto.effectiveShadowLightHex());
    }

    @Test
    void poseEvaluatesFiniteAcrossAllGesturesAndRespectsSurfaceAndOpacityContracts() {
        double[] phases = {0.0, 0.25, 0.5, 0.75, 1.0};
        for (CompanionGesture gesture : CompanionGesture.values()) {
            for (UnfoldQuadrant quadrant : UnfoldQuadrant.values()) {
                for (double t : phases) {
                    CompanionPose pose = CompanionPose.evaluateForQuadrant(gesture, t, quadrant);
                    assertAllFinite(pose, gesture + "@" + t + "/" + quadrant);
                }
            }
        }

        // WAKE / SHUTDOWN opacity ramps
        assertEquals(0.0, CompanionPose.evaluate(CompanionGesture.WAKE, 0.0).opacity(), 1e-9);
        assertEquals(1.0, CompanionPose.evaluate(CompanionGesture.WAKE, 0.5).opacity(), 1e-9);
        assertEquals(1.0, CompanionPose.evaluate(CompanionGesture.WAKE, 1.0).opacity(), 1e-9);

        assertEquals(1.0, CompanionPose.evaluate(CompanionGesture.SHUTDOWN, 0.0).opacity(), 1e-9);
        assertEquals(1.0, CompanionPose.evaluate(CompanionGesture.SHUTDOWN, 0.7).opacity(), 1e-9);
        assertEquals(0.5, CompanionPose.evaluate(CompanionGesture.SHUTDOWN, 0.85).opacity(), 1e-6);
        assertEquals(0.0, CompanionPose.evaluate(CompanionGesture.SHUTDOWN, 1.0).opacity(), 1e-9);

        // COMMUNICATE: cut remains 0 while extension grows > 0
        CompanionPose comm = CompanionPose.evaluate(CompanionGesture.COMMUNICATE, 1.0);
        assertEquals(0.0, comm.cut(), 1e-9);
        assertTrue(comm.extension() > 0.0);

        // PRESENT: cut == PI/4 at t=1, axis matches quadrant
        CompanionPose presentUpLeft = CompanionPose.evaluateForQuadrant(
            CompanionGesture.PRESENT, 1.0, UnfoldQuadrant.UP_LEFT
        );
        assertEquals(Math.PI / 4.0, presentUpLeft.cut(), 1e-9);
        assertEquals(5.0 * Math.PI / 4.0, presentUpLeft.axis(), 1e-9);

        CompanionPose presentDownRight = CompanionPose.evaluateForQuadrant(
            CompanionGesture.PRESENT, 1.0, UnfoldQuadrant.DOWN_RIGHT
        );
        assertEquals(Math.PI / 4.0, presentDownRight.cut(), 1e-9);
        assertEquals(Math.PI / 4.0, presentDownRight.axis(), 1e-9);
    }

    private static double relativeLuminance(String hex) {
        double r = srgbToLinear(Integer.parseInt(hex.substring(1, 3), 16) / 255.0);
        double g = srgbToLinear(Integer.parseInt(hex.substring(3, 5), 16) / 255.0);
        double b = srgbToLinear(Integer.parseInt(hex.substring(5, 7), 16) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double srgbToLinear(double c) {
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static void assertAllFinite(CompanionPose p, String label) {
        double[] fields = {
            p.ex(), p.ey(), p.px(), p.py(), p.esize(), p.cap(), p.top(), p.bottom(),
            p.slope(), p.roll(), p.cut(), p.axis(), p.extension(), p.info(),
            p.bob(), p.bodyX(), p.bodyY(), p.opacity()
        };
        for (double v : fields) {
            assertTrue(Double.isFinite(v), "Non-finite value in " + label);
        }
    }
}
