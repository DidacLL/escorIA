package escoria.companion;

import java.util.List;
import java.util.Objects;
import javafx.geometry.Point2D;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.CubicCurveTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;

/**
 * Temporary eye-aperture expressions independent of permanent {@link CompanionMorphology}.
 * <p>
 * Every expression uses a uniform closed 4-segment cubic Bezier topology
 * ({@code left -> top -> right -> bottom -> left}) normalized to unit sclera radius around
 * {@code (0, 0)}, enabling smooth, topology-preserving geometric interpolation without
 * snapping or mid-transition cusps.
 */
public enum CompanionExpression {
    NEUTRAL(
        ApertureShape.fromCircle(0.0, 0.0, 1.0),
        0.0,
        0.0,
        1.0
    ),
    ATTENTIVE(
        ApertureShape.fromUpperQuadLowerQuad(
            new Point2D(-1.0, 0.0),
            new Point2D(0.0, -72.0 / 68.0),
            new Point2D(1.0, 0.0),
            new Point2D(0.0, 72.0 / 68.0)
        ),
        0.0,
        0.0,
        1.0
    ),
    RESTING(
        ApertureShape.fromRestingHalfMoon(
            60.0 / 68.0,
            -23.0 / 68.0,
            62.0 / 68.0
        ),
        0.0,
        5.0 / 68.0,
        1.0
    ),
    SCEPTICAL(
        ApertureShape.fromUpperLineLowerQuad(
            new Point2D(-62.0 / 68.0, -9.0 / 68.0),
            new Point2D(62.0 / 68.0, 9.0 / 68.0),
            new Point2D(0.0, 77.0 / 68.0)
        ),
        0.0,
        17.0 / 68.0,
        1.0
    ),
    ACTIVE(
        ApertureShape.fromUpperQuadLowerQuad(
            new Point2D(-0.95, 0.0),
            new Point2D(0.0, -0.96),
            new Point2D(0.95, 0.0),
            new Point2D(0.0, 0.96)
        ),
        0.0,
        0.0,
        1.08
    ),
    COMPLETE(
        ApertureShape.fromUpperQuadLowerQuad(
            new Point2D(-0.88, 0.04),
            new Point2D(0.0, -0.72),
            new Point2D(0.88, 0.04),
            new Point2D(0.0, 0.62)
        ),
        0.0,
        0.02,
        0.95
    );

    private final ApertureShape aperture;
    private final double pupilOffsetXRatio;
    private final double pupilOffsetYRatio;
    private final double pupilScale;

    CompanionExpression(
        ApertureShape aperture,
        double pupilOffsetXRatio,
        double pupilOffsetYRatio,
        double pupilScale
    ) {
        this.aperture = aperture;
        this.pupilOffsetXRatio = pupilOffsetXRatio;
        this.pupilOffsetYRatio = pupilOffsetYRatio;
        this.pupilScale = pupilScale;
    }

    public ApertureShape aperture() {
        return aperture;
    }

    public double pupilOffsetXRatio() {
        return pupilOffsetXRatio;
    }

    public double pupilOffsetYRatio() {
        return pupilOffsetYRatio;
    }

    public double pupilScale() {
        return pupilScale;
    }

    /** Interpolates linearly between two expressions with {@code t} clamped to {@code [0, 1]}. */
    public static ExpressionFrame interpolate(CompanionExpression from, CompanionExpression to, double t) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        double clamped = clamp01(t);
        return new ExpressionFrame(
            ApertureShape.interpolate(from.aperture, to.aperture, clamped),
            lerp(from.pupilOffsetXRatio, to.pupilOffsetXRatio, clamped),
            lerp(from.pupilOffsetYRatio, to.pupilOffsetYRatio, clamped),
            lerp(from.pupilScale, to.pupilScale, clamped)
        );
    }

    /** Single interpolated expression frame ready for procedural rendering. */
    public record ExpressionFrame(
        ApertureShape aperture,
        double pupilOffsetXRatio,
        double pupilOffsetYRatio,
        double pupilScale
    ) {
        public ExpressionFrame {
            Objects.requireNonNull(aperture, "aperture");
        }
    }

    /**
     * Uniform 4-segment closed cubic Bezier aperture descriptor in normalized sclera-radius space
     * around {@code (0, 0)}.
     * <p>
     * Topology: {@code left -> top -> right -> bottom -> left}.
     */
    public record ApertureShape(
        Point2D left,
        Point2D upperLeftControl1,
        Point2D upperLeftControl2,
        Point2D top,
        Point2D upperRightControl1,
        Point2D upperRightControl2,
        Point2D right,
        Point2D lowerRightControl1,
        Point2D lowerRightControl2,
        Point2D bottom,
        Point2D lowerLeftControl1,
        Point2D lowerLeftControl2
    ) {
        public ApertureShape {
            Objects.requireNonNull(left, "left");
            Objects.requireNonNull(upperLeftControl1, "upperLeftControl1");
            Objects.requireNonNull(upperLeftControl2, "upperLeftControl2");
            Objects.requireNonNull(top, "top");
            Objects.requireNonNull(upperRightControl1, "upperRightControl1");
            Objects.requireNonNull(upperRightControl2, "upperRightControl2");
            Objects.requireNonNull(right, "right");
            Objects.requireNonNull(lowerRightControl1, "lowerRightControl1");
            Objects.requireNonNull(lowerRightControl2, "lowerRightControl2");
            Objects.requireNonNull(bottom, "bottom");
            Objects.requireNonNull(lowerLeftControl1, "lowerLeftControl1");
            Objects.requireNonNull(lowerLeftControl2, "lowerLeftControl2");
        }

        public static ApertureShape interpolate(ApertureShape from, ApertureShape to, double t) {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
            double c = clamp01(t);
            return new ApertureShape(
                lerpPoint(from.left, to.left, c),
                lerpPoint(from.upperLeftControl1, to.upperLeftControl1, c),
                lerpPoint(from.upperLeftControl2, to.upperLeftControl2, c),
                lerpPoint(from.top, to.top, c),
                lerpPoint(from.upperRightControl1, to.upperRightControl1, c),
                lerpPoint(from.upperRightControl2, to.upperRightControl2, c),
                lerpPoint(from.right, to.right, c),
                lerpPoint(from.lowerRightControl1, to.lowerRightControl1, c),
                lerpPoint(from.lowerRightControl2, to.lowerRightControl2, c),
                lerpPoint(from.bottom, to.bottom, c),
                lerpPoint(from.lowerLeftControl1, to.lowerLeftControl1, c),
                lerpPoint(from.lowerLeftControl2, to.lowerLeftControl2, c)
            );
        }

        /** Materializes this normalized shape into a closed JavaFX {@link Path}. */
        public Path toPath(double centerX, double centerY, double radius) {
            var path = new Path();
            applyToPath(path, centerX, centerY, radius);
            return path;
        }

        /** Updates an existing {@link Path} in-place with scaled/translated Bezier elements. */
        public void applyToPath(Path path, double centerX, double centerY, double radius) {
            Objects.requireNonNull(path, "path");
            path.getElements().setAll(
                new MoveTo(centerX + left.getX() * radius, centerY + left.getY() * radius),
                new CubicCurveTo(
                    centerX + upperLeftControl1.getX() * radius, centerY + upperLeftControl1.getY() * radius,
                    centerX + upperLeftControl2.getX() * radius, centerY + upperLeftControl2.getY() * radius,
                    centerX + top.getX() * radius, centerY + top.getY() * radius
                ),
                new CubicCurveTo(
                    centerX + upperRightControl1.getX() * radius, centerY + upperRightControl1.getY() * radius,
                    centerX + upperRightControl2.getX() * radius, centerY + upperRightControl2.getY() * radius,
                    centerX + right.getX() * radius, centerY + right.getY() * radius
                ),
                new CubicCurveTo(
                    centerX + lowerRightControl1.getX() * radius, centerY + lowerRightControl1.getY() * radius,
                    centerX + lowerRightControl2.getX() * radius, centerY + lowerRightControl2.getY() * radius,
                    centerX + bottom.getX() * radius, centerY + bottom.getY() * radius
                ),
                new CubicCurveTo(
                    centerX + lowerLeftControl1.getX() * radius, centerY + lowerLeftControl1.getY() * radius,
                    centerX + lowerLeftControl2.getX() * radius, centerY + lowerLeftControl2.getY() * radius,
                    centerX + left.getX() * radius, centerY + left.getY() * radius
                ),
                new ClosePath()
            );
        }

        /** Evaluates one of the 4 cubic Bezier segments ({@code 0..3}) at parameter {@code u ∈ [0, 1]}. */
        public Point2D evaluateSegment(int segmentIndex, double u) {
            double c = clamp01(u);
            Point2D p0;
            Point2D p1;
            Point2D p2;
            Point2D p3;
            switch (segmentIndex) {
                case 0 -> {
                    p0 = left;
                    p1 = upperLeftControl1;
                    p2 = upperLeftControl2;
                    p3 = top;
                }
                case 1 -> {
                    p0 = top;
                    p1 = upperRightControl1;
                    p2 = upperRightControl2;
                    p3 = right;
                }
                case 2 -> {
                    p0 = right;
                    p1 = lowerRightControl1;
                    p2 = lowerRightControl2;
                    p3 = bottom;
                }
                case 3 -> {
                    p0 = bottom;
                    p1 = lowerLeftControl1;
                    p2 = lowerLeftControl2;
                    p3 = left;
                }
                default -> throw new IllegalArgumentException("segmentIndex must be 0..3, got " + segmentIndex);
            }
            double omt = 1.0 - c;
            double b0 = omt * omt * omt;
            double b1 = 3.0 * omt * omt * c;
            double b2 = 3.0 * omt * c * c;
            double b3 = c * c * c;
            return new Point2D(
                b0 * p0.getX() + b1 * p1.getX() + b2 * p2.getX() + b3 * p3.getX(),
                b0 * p0.getY() + b1 * p1.getY() + b2 * p2.getY() + b3 * p3.getY()
            );
        }

        public List<Point2D> controlPoints() {
            return List.of(
                left, upperLeftControl1, upperLeftControl2,
                top, upperRightControl1, upperRightControl2,
                right, lowerRightControl1, lowerRightControl2,
                bottom, lowerLeftControl1, lowerLeftControl2
            );
        }

        static ApertureShape fromCircle(double cx, double cy, double r) {
            double k = (4.0 / 3.0) * (Math.sqrt(2.0) - 1.0);
            return new ApertureShape(
                new Point2D(cx - r, cy),
                new Point2D(cx - r, cy - k * r),
                new Point2D(cx - k * r, cy - r),
                new Point2D(cx, cy - r),
                new Point2D(cx + k * r, cy - r),
                new Point2D(cx + r, cy - k * r),
                new Point2D(cx + r, cy),
                new Point2D(cx + r, cy + k * r),
                new Point2D(cx + k * r, cy + r),
                new Point2D(cx, cy + r),
                new Point2D(cx - k * r, cy + r),
                new Point2D(cx - r, cy + k * r)
            );
        }

        static ApertureShape fromUpperQuadLowerQuad(
            Point2D left,
            Point2D upperCtrl,
            Point2D right,
            Point2D lowerCtrl
        ) {
            Point2D[] upper = splitQuadraticToCubics(left, upperCtrl, right);
            Point2D[] lower = splitQuadraticToCubics(right, lowerCtrl, left);
            return new ApertureShape(
                left,
                upper[0], upper[1], upper[2], upper[3], upper[4],
                right,
                lower[0], lower[1], lower[2], lower[3], lower[4]
            );
        }

        static ApertureShape fromUpperLineLowerQuad(
            Point2D left,
            Point2D right,
            Point2D lowerCtrl
        ) {
            Point2D[] upper = splitLineToCubics(left, right);
            Point2D[] lower = splitQuadraticToCubics(right, lowerCtrl, left);
            return new ApertureShape(
                left,
                upper[0], upper[1], upper[2], upper[3], upper[4],
                right,
                lower[0], lower[1], lower[2], lower[3], lower[4]
            );
        }

        static ApertureShape fromRestingHalfMoon(double halfChord, double topY, double arcRadius) {
            Point2D left = new Point2D(-halfChord, topY);
            Point2D right = new Point2D(halfChord, topY);
            Point2D[] upper = splitLineToCubics(left, right);

            double dyCenter = Math.sqrt(arcRadius * arcRadius - halfChord * halfChord);
            double arcCenterY = topY - dyCenter;
            double thetaRight = Math.atan2(dyCenter, halfChord);
            double thetaBottom = Math.PI * 0.5;
            double thetaLeft = Math.PI - thetaRight;

            Point2D[] arcRightToBottom = arcCubicControls(0.0, arcCenterY, arcRadius, thetaRight, thetaBottom);
            Point2D[] arcBottomToLeft = arcCubicControls(0.0, arcCenterY, arcRadius, thetaBottom, thetaLeft);
            Point2D bottom = new Point2D(0.0, arcCenterY + arcRadius);

            return new ApertureShape(
                left,
                upper[0], upper[1], upper[2], upper[3], upper[4],
                right,
                arcRightToBottom[0], arcRightToBottom[1],
                bottom,
                arcBottomToLeft[0], arcBottomToLeft[1]
            );
        }

        private static Point2D[] splitLineToCubics(Point2D p0, Point2D p1) {
            Point2D mid = lerpPoint(p0, p1, 0.5);
            return new Point2D[] {
                lerpPoint(p0, mid, 1.0 / 3.0),
                lerpPoint(p0, mid, 2.0 / 3.0),
                mid,
                lerpPoint(mid, p1, 1.0 / 3.0),
                lerpPoint(mid, p1, 2.0 / 3.0)
            };
        }

        private static Point2D[] splitQuadraticToCubics(Point2D p0, Point2D ctrl, Point2D p2) {
            Point2D q0 = lerpPoint(p0, ctrl, 0.5);
            Point2D q1 = lerpPoint(ctrl, p2, 0.5);
            Point2D mid = lerpPoint(q0, q1, 0.5);
            return new Point2D[] {
                lerpPoint(p0, q0, 2.0 / 3.0),
                lerpPoint(mid, q0, 2.0 / 3.0),
                mid,
                lerpPoint(mid, q1, 2.0 / 3.0),
                lerpPoint(p2, q1, 2.0 / 3.0)
            };
        }

        private static Point2D[] arcCubicControls(
            double cx,
            double cy,
            double r,
            double a0,
            double a1
        ) {
            double delta = a1 - a0;
            double k = (4.0 / 3.0) * Math.tan(delta * 0.25);
            double x0 = cx + r * Math.cos(a0);
            double y0 = cy + r * Math.sin(a0);
            double x1 = cx + r * Math.cos(a1);
            double y1 = cy + r * Math.sin(a1);
            return new Point2D[] {
                new Point2D(x0 - k * r * Math.sin(a0), y0 + k * r * Math.cos(a0)),
                new Point2D(x1 + k * r * Math.sin(a1), y1 - k * r * Math.cos(a1))
            };
        }
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static Point2D lerpPoint(Point2D a, Point2D b, double t) {
        return new Point2D(lerp(a.getX(), b.getX(), t), lerp(a.getY(), b.getY(), t));
    }
}
