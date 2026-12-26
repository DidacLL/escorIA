package escoria.companion;

import escoria.companion.UnfoldGeometry.StageBounds;
import escoria.companion.UnfoldGeometry.UnfoldFrame;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnfoldGeometryTest {

    private static final double EPS = 1e-6;

    @ParameterizedTest
    @EnumSource(UnfoldQuadrant.class)
    void retractedFrameAtZeroIsClosedCircleWithCollapsedAxesAndZeroContentOpacity(UnfoldQuadrant quadrant) {
        CompanionMorphology morphology = CompanionMorphology.DEFAULT;
        double r = morphology.radius();

        UnfoldFrame frame = UnfoldGeometry.compute(0.0, morphology, quadrant, 320.0, 240.0);

        assertTrue(frame.isClosedCircle());
        assertTrue(frame.halfAngleRad() <= UnfoldGeometry.CLOSED_CIRCLE_EPSILON);
        assertEquals(0.0, frame.halfAngleRad(), EPS);
        assertEquals(0.0, frame.contentOpacity(), EPS);
        assertEquals(0.0, frame.eyeShiftX(), EPS);
        assertEquals(0.0, frame.eyeShiftY(), EPS);

        double distA = Math.hypot(frame.axisEndA().getX() - frame.centerX(), frame.axisEndA().getY() - frame.centerY());
        double distB = Math.hypot(frame.axisEndB().getX() - frame.centerX(), frame.axisEndB().getY() - frame.centerY());
        assertEquals(r, distA, EPS);
        assertEquals(r, distB, EPS);
    }

    @ParameterizedTest
    @EnumSource(UnfoldQuadrant.class)
    void unfoldedFrameAtOneFormsExactRightAngleRectangleWithFullContentOpacity(UnfoldQuadrant quadrant) {
        CompanionMorphology morphology = CompanionMorphology.DEFAULT;
        double r = morphology.radius();
        double expectedW = r + morphology.unfoldWidth();
        double expectedH = r + morphology.unfoldHeight();

        UnfoldFrame frame = UnfoldGeometry.compute(1.0, morphology, quadrant, 500.0, 400.0);

        assertFalse(frame.isClosedCircle());
        assertEquals(Math.PI / 4.0, frame.halfAngleRad(), EPS);
        assertEquals(1.0, frame.contentOpacity(), EPS);

        Point2D c = new Point2D(frame.centerX(), frame.centerY());
        Point2D a = frame.axisEndA();
        Point2D b = frame.axisEndB();
        Point2D f = frame.farCornerF();

        Point2D vecA = a.subtract(c);
        Point2D vecB = b.subtract(c);
        Point2D vecF = f.subtract(c);

        // Perpendicular axes: (A - C) · (B - C) == 0
        double dot = vecA.getX() * vecB.getX() + vecA.getY() * vecB.getY();
        assertEquals(0.0, dot, 1e-9);

        // Far corner completes parallelogram/rectangle: F - C == (A - C) + (B - C)
        assertEquals(vecA.getX() + vecB.getX(), vecF.getX(), 1e-9);
        assertEquals(vecA.getY() + vecB.getY(), vecF.getY(), 1e-9);

        // Rectangle dimensions match (R + unfoldWidth) x (R + unfoldHeight) in screen orientation
        assertEquals(expectedW, frame.surfaceBounds().getWidth(), 1e-6);
        assertEquals(expectedH, frame.surfaceBounds().getHeight(), 1e-6);
        assertEquals(quadrant.dirX() * expectedW, vecF.getX(), 1e-6);
        assertEquals(quadrant.dirY() * expectedH, vecF.getY(), 1e-6);
    }

    @ParameterizedTest
    @EnumSource(UnfoldQuadrant.class)
    void javaFxArcAnglesMatchCanvasCutEndpointsAcrossAllQuadrants(UnfoldQuadrant quadrant) {
        CompanionMorphology morphology = CompanionMorphology.DEFAULT;
        double[] samples = {0.15, 0.35, 0.48, 0.75, 1.0};

        for (double t : samples) {
            UnfoldFrame frame = UnfoldGeometry.compute(t, morphology, quadrant);
            assertFalse(frame.isClosedCircle());

            // JavaFX Arc angles are counter-clockwise degrees from +X (where +Y is down).
            // Converting JavaFX deg back to Y-down screen unit vector: (cos(-rad), sin(-rad)).
            double startRadFx = Math.toRadians(frame.bodyStartAngleDeg());
            double endRadFx = Math.toRadians(frame.bodyStartAngleDeg() + frame.bodyArcExtentDeg());

            Point2D fxStartUnit = new Point2D(Math.cos(-startRadFx), Math.sin(-startRadFx));
            Point2D fxEndUnit = new Point2D(Math.cos(-endRadFx), Math.sin(-endRadFx));

            Point2D c = new Point2D(frame.centerX(), frame.centerY());
            Point2D unitA = frame.axisEndA().subtract(c).normalize();
            Point2D unitB = frame.axisEndB().subtract(c).normalize();

            // Arc sweeps clockwise in Y-down from a2 (axisEndB) across the remaining body to a1 (axisEndA)
            assertEquals(unitB.getX(), fxStartUnit.getX(), 1e-9, "start X at t=" + t + " quadrant=" + quadrant);
            assertEquals(unitB.getY(), fxStartUnit.getY(), 1e-9, "start Y at t=" + t + " quadrant=" + quadrant);
            assertEquals(unitA.getX(), fxEndUnit.getX(), 1e-9, "end X at t=" + t + " quadrant=" + quadrant);
            assertEquals(unitA.getY(), fxEndUnit.getY(), 1e-9, "end Y at t=" + t + " quadrant=" + quadrant);

            // Arc extent is negative (CW in JavaFX Y-down) and equals -(360° - 2*halfAngle°)
            double expectedExtent = -(360.0 - Math.toDegrees(2.0 * frame.halfAngleRad()));
            assertEquals(expectedExtent, frame.bodyArcExtentDeg(), 1e-9);

            // Arc midpoint lies directly opposite the opening bisector (-dirX, -dirY)
            double midRadFx = Math.toRadians(frame.bodyStartAngleDeg() + frame.bodyArcExtentDeg() * 0.5);
            Point2D midUnit = new Point2D(Math.cos(-midRadFx), Math.sin(-midRadFx));
            double expectedMidX = -Math.cos(quadrant.theta0Rad());
            double expectedMidY = -Math.sin(quadrant.theta0Rad());
            assertEquals(expectedMidX, midUnit.getX(), 1e-9);
            assertEquals(expectedMidY, midUnit.getY(), 1e-9);
        }
    }

    @ParameterizedTest
    @EnumSource(UnfoldQuadrant.class)
    void eyeShiftMovesAwayFromOpeningMouthIntoRemainingSector(UnfoldQuadrant quadrant) {
        CompanionMorphology morphology = CompanionMorphology.DEFAULT;
        double r = morphology.radius();

        double mouthDirX = Math.cos(quadrant.theta0Rad());
        double mouthDirY = Math.sin(quadrant.theta0Rad());
        double prevOppositeProjection = Double.NEGATIVE_INFINITY;

        for (int step = 0; step <= 10; step++) {
            double t = step / 10.0;
            UnfoldFrame frame = UnfoldGeometry.compute(t, morphology, quadrant);

            double relScleraX = morphology.scleraRestOffsetX() + frame.eyeShiftX();
            double relScleraY = morphology.scleraRestOffsetY() + frame.eyeShiftY();

            // Projection onto (-mouthDirX, -mouthDirY) — away from the opening mouth
            double oppositeProjection = -(relScleraX * mouthDirX + relScleraY * mouthDirY);
            if (step > 0) {
                assertTrue(oppositeProjection >= prevOppositeProjection - 1e-9,
                    "Sclera must not move back toward mouth during unfold at t=" + t);
            }
            prevOppositeProjection = oppositeProjection;

            // Shifted sclera center remains well inside the outer body radius
            assertTrue(Math.hypot(relScleraX, relScleraY) < r);

            // Once aperture is open (t >= 0.48), sclera sits firmly in the opposite (-dirX, -dirY) quadrant
            if (t >= 0.48) {
                assertTrue(relScleraX * (-quadrant.dirX()) > 0.0,
                    "Sclera X should sit opposite dirX for " + quadrant + " at t=" + t);
                assertTrue(relScleraY * (-quadrant.dirY()) > 0.0,
                    "Sclera Y should sit opposite dirY for " + quadrant + " at t=" + t);
                // Angle between shifted sclera vector and mouth bisector is strictly > 45 deg (outside 90 deg mouth)
                double cosToMouth = (relScleraX * mouthDirX + relScleraY * mouthDirY)
                    / Math.hypot(relScleraX, relScleraY);
                assertTrue(cosToMouth < 0.0, "Shifted sclera should be in opposite half-plane from mouth");
            }
        }
    }

    @ParameterizedTest
    @EnumSource(UnfoldQuadrant.class)
    void cornerAnchorScreenPositionIsInvariantAcrossEntireUnfoldAndRetractCycle(UnfoldQuadrant quadrant) {
        CompanionMorphology morphology = CompanionMorphology.DEFAULT;
        double anchorX = 1234.5;
        double anchorY = 678.25;
        double padding = 20.0;

        double prevHalfAngle = -1.0;
        double prevLenA = -1.0;
        double prevLenB = -1.0;

        // Forward sweep 0 -> 1
        for (int i = 0; i <= 20; i++) {
            double t = i / 20.0;
            UnfoldFrame forward = UnfoldGeometry.compute(t, morphology, quadrant, anchorX, anchorY, padding);
            StageBounds sb = forward.stageBounds();

            assertEquals(anchorX, sb.stageX() + sb.centerX(), 1e-9);
            assertEquals(anchorY, sb.stageY() + sb.centerY(), 1e-9);
            assertEquals(sb.centerX(), forward.centerX(), 1e-9);
            assertEquals(sb.centerY(), forward.centerY(), 1e-9);

            double lenA = Math.hypot(forward.axisEndA().getX() - forward.centerX(),
                forward.axisEndA().getY() - forward.centerY());
            double lenB = Math.hypot(forward.axisEndB().getX() - forward.centerX(),
                forward.axisEndB().getY() - forward.centerY());
            assertTrue(forward.halfAngleRad() >= prevHalfAngle - 1e-9);
            assertTrue(lenA >= prevLenA - 1e-9);
            assertTrue(lenB >= prevLenB - 1e-9);

            // Symmetric retract lookup at the same t yields identical geometry
            UnfoldFrame reverse = UnfoldGeometry.compute(t, morphology, quadrant, anchorX, anchorY, padding);
            assertEquals(forward, reverse);

            prevHalfAngle = forward.halfAngleRad();
            prevLenA = lenA;
            prevLenB = lenB;
        }
    }

    @Test
    void clampsOutOfBoundsProgressAndRejectsInvalidArguments() {
        UnfoldFrame neg = UnfoldGeometry.compute(-0.5, CompanionMorphology.DEFAULT, UnfoldQuadrant.UP_LEFT);
        UnfoldFrame zero = UnfoldGeometry.compute(0.0, CompanionMorphology.DEFAULT, UnfoldQuadrant.UP_LEFT);
        UnfoldFrame nan = UnfoldGeometry.compute(Double.NaN, CompanionMorphology.DEFAULT, UnfoldQuadrant.UP_LEFT);
        assertEquals(zero, neg);
        assertEquals(zero, nan);

        UnfoldFrame over = UnfoldGeometry.compute(1.5, CompanionMorphology.DEFAULT, UnfoldQuadrant.UP_LEFT);
        UnfoldFrame one = UnfoldGeometry.compute(1.0, CompanionMorphology.DEFAULT, UnfoldQuadrant.UP_LEFT);
        assertEquals(one, over);

        assertThrows(NullPointerException.class,
            () -> UnfoldGeometry.compute(0.5, null, UnfoldQuadrant.UP_LEFT));
        assertThrows(NullPointerException.class,
            () -> UnfoldGeometry.compute(0.5, CompanionMorphology.DEFAULT, null));
        assertThrows(IllegalArgumentException.class,
            () -> UnfoldGeometry.compute(0.5, CompanionMorphology.DEFAULT, UnfoldQuadrant.UP_LEFT, 0, 0, -1.0));
    }

    @Test
    void unfoldQuadrantSelectsInteriorFacingQuadrantForScreenBounds() {
        Rectangle2D screen = new Rectangle2D(0, 0, 1920, 1080);
        assertEquals(UnfoldQuadrant.UP_LEFT, UnfoldQuadrant.forScreenPoint(1800, 950, screen));
        assertEquals(UnfoldQuadrant.UP_RIGHT, UnfoldQuadrant.forScreenPoint(120, 950, screen));
        assertEquals(UnfoldQuadrant.DOWN_LEFT, UnfoldQuadrant.forScreenPoint(1800, 100, screen));
        assertEquals(UnfoldQuadrant.DOWN_RIGHT, UnfoldQuadrant.forScreenPoint(120, 100, screen));
    }
}
