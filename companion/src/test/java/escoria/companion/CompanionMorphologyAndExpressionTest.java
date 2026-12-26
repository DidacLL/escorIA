package escoria.companion;

import escoria.companion.CompanionExpression.ApertureShape;
import escoria.companion.CompanionExpression.ExpressionFrame;
import escoria.companion.CompanionMorphology.PupilShape;
import javafx.geometry.Point2D;
import javafx.scene.paint.Color;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.CubicCurveTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompanionMorphologyAndExpressionTest {

    private static final double EPS = 1e-6;

    @Test
    void defaultMorphologyMatchesConsolidatedSingleEyeProportions() {
        CompanionMorphology def = CompanionMorphology.DEFAULT;

        assertEquals(34.0 / 53.0, def.scleraRatio(), 1e-9);
        assertEquals(-14.0 / 53.0, def.scleraOffsetXRatio(), 1e-9);
        assertEquals(-11.0 / 53.0, def.scleraOffsetYRatio(), 1e-9);

        assertEquals(13.0 / 53.0, def.irisRatio(), 1e-9);
        assertEquals(-24.0 / 53.0, def.irisOffsetXRatio(), 1e-9);
        assertEquals(-20.0 / 53.0, def.irisOffsetYRatio(), 1e-9);

        assertEquals(PupilShape.CIRCLE, def.pupilShape());
        assertEquals(CompanionPalette.MINERAL, def.palette());

        double r = def.radius();
        assertEquals(r * (34.0 / 53.0), def.scleraRadius(), 1e-9);
        assertEquals(r * (13.0 / 53.0), def.irisRadius(), 1e-9);
        assertEquals(r * (-14.0 / 53.0), def.scleraRestOffsetX(), 1e-9);
        assertEquals(r * (-11.0 / 53.0), def.scleraRestOffsetY(), 1e-9);
        assertEquals(r * (-24.0 / 53.0), def.irisRestOffsetX(), 1e-9);
        assertEquals(r * (-20.0 / 53.0), def.irisRestOffsetY(), 1e-9);
    }

    @Test
    void neutralExpressionIsCenteredUnitCircleWithZeroPupilOffset() {
        CompanionExpression neutral = CompanionExpression.NEUTRAL;
        assertEquals(0.0, neutral.pupilOffsetXRatio(), EPS);
        assertEquals(0.0, neutral.pupilOffsetYRatio(), EPS);
        assertEquals(1.0, neutral.pupilScale(), EPS);

        ApertureShape shape = neutral.aperture();
        assertEquals(new Point2D(-1.0, 0.0), shape.left());
        assertEquals(new Point2D(0.0, -1.0), shape.top());
        assertEquals(new Point2D(1.0, 0.0), shape.right());
        assertEquals(new Point2D(0.0, 1.0), shape.bottom());

        for (int seg = 0; seg < 4; seg++) {
            for (int step = 0; step <= 8; step++) {
                Point2D pt = shape.evaluateSegment(seg, step / 8.0);
                assertEquals(1.0, Math.hypot(pt.getX(), pt.getY()), 5e-4,
                    "Neutral unit circle boundary drifted at segment " + seg);
            }
        }
    }

    @Test
    void establishedExpressionsCaptureExpectedSilhouetteLandmarks() {
        ApertureShape attentive = CompanionExpression.ATTENTIVE.aperture();
        assertEquals(-1.0, attentive.left().getX(), EPS);
        assertEquals(1.0, attentive.right().getX(), EPS);
        assertEquals(0.0, attentive.top().getX(), EPS);
        assertTrue(attentive.top().getY() < -0.4);
        assertTrue(attentive.bottom().getY() > 0.4);

        ApertureShape resting = CompanionExpression.RESTING.aperture();
        assertEquals(resting.left().getY(), resting.top().getY(), EPS);
        assertEquals(resting.right().getY(), resting.top().getY(), EPS);
        assertTrue(resting.top().getY() < 0.0);
        assertTrue(resting.bottom().getY() > 0.3);
        assertTrue((resting.bottom().getY() - resting.top().getY()) > 0.6);

        ApertureShape sceptical = CompanionExpression.SCEPTICAL.aperture();
        assertTrue(sceptical.left().getY() < sceptical.right().getY(), "Sceptical upper lid should tilt");
        assertTrue(sceptical.bottom().getY() > 0.5);
    }

    @ParameterizedTest
    @EnumSource(CompanionExpression.class)
    void allExpressionsAndInterpolationsRemainFiniteBoundedAndNonDegenerate(CompanionExpression target) {
        double[] ts = {0.0, 0.25, 0.5, 0.75, 1.0};

        for (CompanionExpression from : CompanionExpression.values()) {
            for (double t : ts) {
                ExpressionFrame frame = CompanionExpression.interpolate(from, target, t);
                assertTrue(Double.isFinite(frame.pupilOffsetXRatio()));
                assertTrue(Double.isFinite(frame.pupilOffsetYRatio()));
                assertTrue(Double.isFinite(frame.pupilScale()) && frame.pupilScale() > 0.2 && frame.pupilScale() < 2.0);

                ApertureShape aperture = frame.aperture();
                double minX = Double.POSITIVE_INFINITY;
                double maxX = Double.NEGATIVE_INFINITY;
                double minY = Double.POSITIVE_INFINITY;
                double maxY = Double.NEGATIVE_INFINITY;

                for (Point2D cp : aperture.controlPoints()) {
                    assertTrue(Double.isFinite(cp.getX()) && Double.isFinite(cp.getY()));
                    assertTrue(Math.abs(cp.getX()) <= 2.0 && Math.abs(cp.getY()) <= 2.0,
                        "Control point out of bounds: " + cp + " for " + from + " -> " + target + " at t=" + t);
                }

                for (int seg = 0; seg < 4; seg++) {
                    for (int step = 0; step <= 4; step++) {
                        Point2D pt = aperture.evaluateSegment(seg, step / 4.0);
                        minX = Math.min(minX, pt.getX());
                        maxX = Math.max(maxX, pt.getX());
                        minY = Math.min(minY, pt.getY());
                        maxY = Math.max(maxY, pt.getY());
                    }
                }

                assertTrue((maxX - minX) > 0.5, "Degenerate aperture width for " + from + "->" + target);
                assertTrue((maxY - minY) > 0.3, "Degenerate aperture height for " + from + "->" + target);

                Path path = aperture.toPath(100.0, 120.0, 30.0);
                assertEquals(6, path.getElements().size());
                assertTrue(path.getElements().get(0) instanceof MoveTo);
                assertTrue(path.getElements().get(1) instanceof CubicCurveTo);
                assertTrue(path.getElements().get(2) instanceof CubicCurveTo);
                assertTrue(path.getElements().get(3) instanceof CubicCurveTo);
                assertTrue(path.getElements().get(4) instanceof CubicCurveTo);
                assertTrue(path.getElements().get(5) instanceof ClosePath);
            }
        }
    }

    @Test
    void expressionsAreIndependentOfMorphologyChanges() {
        ApertureShape before = CompanionExpression.SCEPTICAL.aperture();
        CompanionMorphology custom = CompanionMorphology.DEFAULT
            .withRadius(80.0)
            .withSclera(0.5, 0.1, 0.1)
            .withIris(0.2, 0.0, 0.0)
            .withPupilShape(PupilShape.DIAMOND)
            .withPalette(CompanionPalette.MIST);

        assertEquals(80.0, custom.radius(), EPS);
        assertEquals(before, CompanionExpression.SCEPTICAL.aperture());
        assertEquals(0.0, CompanionExpression.NEUTRAL.pupilOffsetXRatio(), EPS);
        assertEquals(0.0, CompanionExpression.NEUTRAL.pupilOffsetYRatio(), EPS);
    }

    @Test
    void paletteTokensAndPresetsResolveExactHexColors() {
        assertEquals(Color.web("#DDD8C4"), CompanionPalette.color(CompanionPalette.MINERAL_HEX));
        assertEquals(Color.web("#A7B7A7"), CompanionPalette.color(CompanionPalette.SAGE_HEX));
        assertEquals(Color.web("#B5C9CE"), CompanionPalette.color(CompanionPalette.MIST_HEX));
        assertEquals(Color.web("#D3A99A"), CompanionPalette.color(CompanionPalette.CLAY_HEX));
        assertEquals(Color.web("#CB795B"), CompanionPalette.color(CompanionPalette.TERRACOTTA_HEX));
        assertEquals(Color.web("#303736"), CompanionPalette.color(CompanionPalette.GRAPHITE_HEX));

        for (CompanionPalette palette : CompanionPalette.values()) {
            assertNotNull(palette.bodyColor());
            assertNotNull(palette.scleraColor());
            assertNotNull(palette.irisColor());
            assertNotNull(palette.surfaceFillColor());
            assertNotNull(palette.surfaceBorderColor());
            assertNotNull(palette.accentColor());
            assertNotNull(palette.textColor());
            assertEquals(1.0, palette.surfaceFillColor().getOpacity(), EPS);
            assertEquals(palette, CompanionPalette.fromName(palette.name().toLowerCase(), CompanionPalette.MINERAL));
        }

        assertEquals(CompanionPalette.MINERAL, CompanionPalette.fromName("unknown", CompanionPalette.MINERAL));
        assertEquals(CompanionPalette.SAGE, CompanionPalette.fromName(null, CompanionPalette.SAGE));
    }

    @Test
    void pupilShapesAndMorphologyValidationWorkCleanly() {
        for (PupilShape shape : PupilShape.values()) {
            assertFalse(shape.displayName().isBlank());
            assertEquals(shape, PupilShape.fromName(shape.name().toLowerCase(), PupilShape.CIRCLE));
        }
        assertEquals(PupilShape.CIRCLE, PupilShape.fromName("invalid", PupilShape.CIRCLE));

        assertThrows(IllegalArgumentException.class, () -> CompanionMorphology.DEFAULT.withRadius(0.0));
        assertThrows(IllegalArgumentException.class, () -> CompanionMorphology.DEFAULT.withRadius(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> CompanionMorphology.DEFAULT.withUnfoldSize(-10.0, 200.0));
        assertThrows(NullPointerException.class, () -> CompanionMorphology.DEFAULT.withPalette(null));
        assertThrows(NullPointerException.class, () -> CompanionMorphology.DEFAULT.withPupilShape(null));
    }
}
