package escoria.companion;

import java.util.Objects;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

/**
 * Pure deterministic geometry for the Companion's reversible radial unfolding ({@code 0° -> 90°})
 * and corner-anchored {@link StageBounds} calculation.
 */
public final class UnfoldGeometry {
    public static final double DEFAULT_PADDING = 16.0;
    public static final double CLOSED_CIRCLE_EPSILON = 1e-4;

    private static final double ANGLE_PHASE_END = 0.48;
    private static final double EXT_PHASE_START = 0.18;
    private static final double EXT_PHASE_SPAN = 0.57;
    private static final double CONTENT_PHASE_START = 0.82;
    private static final double CONTENT_PHASE_SPAN = 0.18;
    private static final double MAX_HALF_ANGLE_RAD = Math.PI * 0.25;

    private UnfoldGeometry() {
    }

    /** Clamps {@code v} to {@code [0, 1]}. */
    public static double clamp01(double v) {
        if (Double.isNaN(v)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, v));
    }

    /** Smoothstep {@code c*c*(3 - 2*c)} clamped to {@code [0, 1]}. */
    public static double ease(double v) {
        double c = clamp01(v);
        return c * c * (3.0 - 2.0 * c);
    }

    /** Computes an {@link UnfoldFrame} anchored at screen coordinates {@code (0, 0)} with default padding. */
    public static UnfoldFrame compute(
        double t,
        CompanionMorphology morphology,
        UnfoldQuadrant quadrant
    ) {
        return compute(t, morphology, quadrant, 0.0, 0.0, DEFAULT_PADDING);
    }

    /** Computes an {@link UnfoldFrame} anchored at {@code (anchorScreenX, anchorScreenY)} with default padding. */
    public static UnfoldFrame compute(
        double t,
        CompanionMorphology morphology,
        UnfoldQuadrant quadrant,
        double anchorScreenX,
        double anchorScreenY
    ) {
        return compute(t, morphology, quadrant, anchorScreenX, anchorScreenY, DEFAULT_PADDING);
    }

    /** Computes the full geometric frame and corner-anchored Stage bounds for progress {@code t ∈ [0, 1]}. */
    public static UnfoldFrame compute(
        double t,
        CompanionMorphology morphology,
        UnfoldQuadrant quadrant,
        double anchorScreenX,
        double anchorScreenY,
        double padding
    ) {
        Objects.requireNonNull(morphology, "morphology");
        Objects.requireNonNull(quadrant, "quadrant");
        if (!Double.isFinite(padding) || padding < 0.0) {
            throw new IllegalArgumentException("padding must be finite and >= 0, got " + padding);
        }

        double progress = clamp01(t);
        double r = morphology.radius();
        double angleEase = ease(progress / ANGLE_PHASE_END);
        double halfAngleRad = angleEase * MAX_HALF_ANGLE_RAD;
        boolean isClosedCircle = halfAngleRad <= CLOSED_CIRCLE_EPSILON;

        double theta0 = quadrant.theta0Rad();
        double a1 = theta0 - halfAngleRad;
        double a2 = theta0 + halfAngleRad;

        // Convert Y-down Canvas radians (clockwise from +X) to JavaFX Arc CCW degrees.
        double bodyStartAngleDeg = -Math.toDegrees(a2);
        double bodyArcExtentDeg = -(360.0 - Math.toDegrees(2.0 * halfAngleRad));

        double ext = ease((progress - EXT_PHASE_START) / EXT_PHASE_SPAN);
        double w = r + morphology.unfoldWidth() * ext;
        double h = r + morphology.unfoldHeight() * ext;

        double lenA = quadrant.isHorizontalAngleFirst() ? w : h;
        double lenB = quadrant.isHorizontalAngleFirst() ? h : w;

        double relAx = Math.cos(a1) * lenA;
        double relAy = Math.sin(a1) * lenA;
        double relBx = Math.cos(a2) * lenB;
        double relBy = Math.sin(a2) * lenB;
        double relFx = relAx + relBx;
        double relFy = relAy + relBy;

        double minX = -r;
        double maxX = r;
        double minY = -r;
        double maxY = r;
        if (!isClosedCircle) {
            minX = Math.min(minX, Math.min(relAx, Math.min(relBx, relFx)));
            maxX = Math.max(maxX, Math.max(relAx, Math.max(relBx, relFx)));
            minY = Math.min(minY, Math.min(relAy, Math.min(relBy, relFy)));
            maxY = Math.max(maxY, Math.max(relAy, Math.max(relBy, relFy)));
        }

        double localMinX = minX - padding;
        double localMaxX = maxX + padding;
        double localMinY = minY - padding;
        double localMaxY = maxY + padding;

        double stageWidth = localMaxX - localMinX;
        double stageHeight = localMaxY - localMinY;
        double centerX = -localMinX;
        double centerY = -localMinY;
        double stageX = anchorScreenX - centerX;
        double stageY = anchorScreenY - centerY;
        var stageBounds = new StageBounds(stageX, stageY, stageWidth, stageHeight, centerX, centerY);

        var axisEndA = new Point2D(centerX + relAx, centerY + relAy);
        var axisEndB = new Point2D(centerX + relBx, centerY + relBy);
        var farCornerF = new Point2D(centerX + relFx, centerY + relFy);

        double surfMinX = Math.min(Math.min(centerX, axisEndA.getX()), Math.min(axisEndB.getX(), farCornerF.getX()));
        double surfMaxX = Math.max(Math.max(centerX, axisEndA.getX()), Math.max(axisEndB.getX(), farCornerF.getX()));
        double surfMinY = Math.min(Math.min(centerY, axisEndA.getY()), Math.min(axisEndB.getY(), farCornerF.getY()));
        double surfMaxY = Math.max(Math.max(centerY, axisEndA.getY()), Math.max(axisEndB.getY(), farCornerF.getY()));
        var surfaceBounds = new Rectangle2D(surfMinX, surfMinY, Math.max(0.0, surfMaxX - surfMinX), Math.max(0.0, surfMaxY - surfMinY));

        var contentBounds = computeContentBounds(quadrant, centerX, centerY, r, surfaceBounds);

        // Shift sclera and iris away from the opening mouth into the remaining 270-degree sector.
        double targetScleraMag = Math.max(
            0.28,
            Math.max(Math.abs(morphology.scleraOffsetXRatio()), Math.abs(morphology.scleraOffsetYRatio())) + 0.02
        );
        double targetScleraX = -quadrant.dirX() * targetScleraMag * r;
        double targetScleraY = -quadrant.dirY() * targetScleraMag * r;
        double eyeShiftX = (targetScleraX - morphology.scleraRestOffsetX()) * angleEase;
        double eyeShiftY = (targetScleraY - morphology.scleraRestOffsetY()) * angleEase;

        double targetIrisX = -quadrant.dirX() * 0.24 * r;
        double targetIrisY = -quadrant.dirY() * 0.24 * r;
        double irisShiftX = (targetIrisX - morphology.irisRestOffsetX()) * angleEase;
        double irisShiftY = (targetIrisY - morphology.irisRestOffsetY()) * angleEase;

        double contentOpacity = ease((progress - CONTENT_PHASE_START) / CONTENT_PHASE_SPAN);

        return new UnfoldFrame(
            progress,
            quadrant,
            r,
            halfAngleRad,
            isClosedCircle,
            a1,
            a2,
            bodyStartAngleDeg,
            bodyArcExtentDeg,
            centerX,
            centerY,
            axisEndA,
            axisEndB,
            farCornerF,
            surfaceBounds,
            contentBounds,
            eyeShiftX,
            eyeShiftY,
            irisShiftX,
            irisShiftY,
            contentOpacity,
            stageBounds
        );
    }

    /** Convenience helper returning only the corner-anchored {@link StageBounds} at {@code t}. */
    public static StageBounds stageBounds(
        double t,
        CompanionMorphology morphology,
        UnfoldQuadrant quadrant,
        double anchorScreenX,
        double anchorScreenY,
        double padding
    ) {
        return compute(t, morphology, quadrant, anchorScreenX, anchorScreenY, padding).stageBounds();
    }

    private static Rectangle2D computeContentBounds(
        UnfoldQuadrant quadrant,
        double centerX,
        double centerY,
        double r,
        Rectangle2D surfaceBounds
    ) {
        double inset = 16.0;
        double bodyClearance = r + 8.0;
        double cMinX = quadrant.dirX() < 0 ? surfaceBounds.getMinX() + inset : centerX + inset;
        double cMaxX = quadrant.dirX() < 0 ? centerX - inset : surfaceBounds.getMaxX() - inset;
        double cMinY = quadrant.dirY() < 0 ? surfaceBounds.getMinY() + inset : centerY + bodyClearance;
        double cMaxY = quadrant.dirY() < 0 ? centerY - bodyClearance : surfaceBounds.getMaxY() - inset;
        double width = Math.max(0.0, cMaxX - cMinX);
        double height = Math.max(0.0, cMaxY - cMinY);
        if (width == 0.0 || height == 0.0) {
            return new Rectangle2D(cMinX, cMinY, 0.0, 0.0);
        }
        return new Rectangle2D(cMinX, cMinY, width, height);
    }

    /** Corner-anchored desktop Stage bounds keeping {@code (stageX + centerX, stageY + centerY)} invariant. */
    public record StageBounds(
        double stageX,
        double stageY,
        double stageWidth,
        double stageHeight,
        double centerX,
        double centerY
    ) {
    }

    /** Complete geometric state of the Companion at unfolding progress {@code t ∈ [0, 1]}. */
    public record UnfoldFrame(
        double t,
        UnfoldQuadrant quadrant,
        double radius,
        double halfAngleRad,
        boolean isClosedCircle,
        double a1Rad,
        double a2Rad,
        double bodyStartAngleDeg,
        double bodyArcExtentDeg,
        double centerX,
        double centerY,
        Point2D axisEndA,
        Point2D axisEndB,
        Point2D farCornerF,
        Rectangle2D surfaceBounds,
        Rectangle2D contentBounds,
        double eyeShiftX,
        double eyeShiftY,
        double irisShiftX,
        double irisShiftY,
        double contentOpacity,
        StageBounds stageBounds
    ) {
    }
}
