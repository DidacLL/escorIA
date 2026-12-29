package escoria.companion;

import java.util.Objects;
import javafx.geometry.VPos;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontSmoothingType;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

/**
 * Stateless procedural JavaFX {@link GraphicsContext} renderer faithful to the accepted 27 Dec
 * Companion design study ({@code escorIA-companion-design-study.html}).
 *
 * <p>Layer order back-to-front:
 * <ol>
 *   <li>Dark chromatic shadow impression (lowest Z, screen-space {@code (+dx, +dy)}, alpha {@code 0.72})</li>
 *   <li>Light chromatic shadow impression (opposing {@code (-dx, -dy)}, alpha {@code 0.66})</li>
 *   <li>Body silhouette (with optional 90-degree radial aperture cut)</li>
 *   <li>Unfolded filled panel + accent wedge, or integral brief communication facet</li>
 *   <li>Interactive JavaFX surface content (hosted between back and eye layers)</li>
 *   <li>Eye (clipped to full body silhouette when closed, never cut by aperture) and pupil</li>
 * </ol>
 */
public final class CompanionRenderer {
    private static final double TAU = 2.0 * Math.PI;
    private static final double DARK_SHADOW_ALPHA = 0.72;
    private static final double LIGHT_SHADOW_ALPHA = 0.66;
    private static final double BRIEF_ACCENT_MAX_TIP = 42.0;
    private static final double BRIEF_ACCENT_TIP_RATIO = 0.24;

    private CompanionRenderer() {
    }

    /** Renders shadow impressions, body (with aperture cut), and unfolded panel or brief facet. */
    public static void drawBackLayer(
        GraphicsContext gc,
        double width,
        double height,
        CompanionMorphology morphology,
        CompanionGesture gesture,
        CompanionPose pose,
        UnfoldQuadrant quadrant,
        UnfoldGeometry.SurfaceFrame frame,
        String briefMessage,
        double creatureOpacity
    ) {
        Objects.requireNonNull(gc, "gc");
        Objects.requireNonNull(morphology, "morphology");
        Objects.requireNonNull(gesture, "gesture");
        Objects.requireNonNull(pose, "pose");
        Objects.requireNonNull(quadrant, "quadrant");
        Objects.requireNonNull(frame, "frame");

        gc.clearRect(0, 0, width, height);
        if (pose.opacity() <= 1e-4) {
            return;
        }

        double r = morphology.radius();
        double cx = frame.stageBounds().centerX();
        double cy = frame.stageBounds().centerY();

        gc.save();
        gc.setGlobalAlpha(pose.opacity() * creatureOpacity);
        drawBodyAndShadows(gc, morphology, pose, r, cx, cy);
        if (gesture.isSurfaceGesture()) {
            gc.setGlobalAlpha(pose.opacity());
            drawSurface(gc, morphology, gesture, pose, quadrant, frame, r, cx, cy, briefMessage);
        }
        gc.restore();
    }

    /** Renders the foreground eye (with cap/eyelid clips, never cut by aperture) and pupil. */
    public static void drawEyeLayer(
        GraphicsContext gc,
        double width,
        double height,
        CompanionMorphology morphology,
        CompanionGesture gesture,
        CompanionPose pose,
        UnfoldGeometry.SurfaceFrame frame,
        double creatureOpacity
    ) {
        Objects.requireNonNull(gc, "gc");
        Objects.requireNonNull(morphology, "morphology");
        Objects.requireNonNull(gesture, "gesture");
        Objects.requireNonNull(pose, "pose");
        Objects.requireNonNull(frame, "frame");

        gc.clearRect(0, 0, width, height);
        if (pose.opacity() <= 1e-4) {
            return;
        }

        double r = morphology.radius();
        double cx = frame.stageBounds().centerX();
        double cy = frame.stageBounds().centerY();

        gc.save();
        gc.setGlobalAlpha(pose.opacity() * creatureOpacity);
        gc.translate(cx, cy + pose.bob() * r);
        gc.scale(r, r);
        gc.rotate(Math.toDegrees(pose.roll()));

        // Clip eye to full body silhouette only when not presenting a surface or attached to a corner.
        if (!gesture.isSurfaceGesture() && gesture != CompanionGesture.CORNER) {
            traceShape(gc, morphology.bodyShape(), 0.0, 0.0, 1.0, pose.bodyX(), pose.bodyY());
            gc.clip();
        }

        double er = morphology.eyeScale() * pose.esize();
        double capRatio = Math.min(1.0, pose.cap() / 0.65);
        double capRadius = er * (1.9 - 0.7 * capRatio);
        double off = er * pose.cap();

        traceShape(gc, morphology.eyeShape(), pose.ex(), pose.ey(), er, 1.0, 1.0);
        gc.clip();
        traceShape(gc, CompanionShape.CIRCLE, pose.ex(), pose.ey() - off, capRadius, 1.0, 1.0);
        gc.clip();
        traceShape(gc, CompanionShape.CIRCLE, pose.ex(), pose.ey() + off, capRadius, 1.0, 1.0);
        gc.clip();

        clipEyelidHalfPlane(gc, pose.top(), 4.0, pose.slope());
        clipEyelidHalfPlane(gc, pose.bottom(), -4.0, pose.slope());

        gc.setFill(morphology.eyeColor());
        gc.fillRect(-4.0, -4.0, 8.0, 8.0);

        // Pupil is painted last and retains its own exact geometry and fill.
        traceShape(gc, morphology.pupilShape(), pose.px(), pose.py(), morphology.pupilScale(), 1.0, 1.0);
        gc.setFill(morphology.pupilColor());
        gc.fill();

        gc.restore();
    }

    private static void drawBodyAndShadows(
        GraphicsContext gc,
        CompanionMorphology morphology,
        CompanionPose pose,
        double r,
        double cx,
        double cy
    ) {
        gc.save();
        gc.translate(cx, cy + pose.bob() * r);
        gc.scale(r, r);
        gc.rotate(Math.toDegrees(pose.roll()));

        double dx = morphology.shadowOffsetX();
        double dy = morphology.shadowOffsetY();
        if (Math.abs(dx) > 1e-6 || Math.abs(dy) > 1e-6) {
            copyBody(gc, morphology, pose, morphology.effectiveShadowDarkColor(), dx, dy, DARK_SHADOW_ALPHA);
            copyBody(gc, morphology, pose, morphology.effectiveShadowLightColor(), -dx, -dy, LIGHT_SHADOW_ALPHA);
        }
        copyBody(gc, morphology, pose, morphology.bodyColor(), 0.0, 0.0, 1.0);
        gc.restore();
    }

    private static void copyBody(
        GraphicsContext gc,
        CompanionMorphology morphology,
        CompanionPose pose,
        Color fill,
        double dx,
        double dy,
        double alpha
    ) {
        gc.save();
        // Keep shadow offset in screen space so it does not orbit when the creature rolls.
        double cos = Math.cos(pose.roll());
        double sin = Math.sin(pose.roll());
        gc.translate(dx * cos + dy * sin, -dx * sin + dy * cos);
        gc.setGlobalAlpha(gc.getGlobalAlpha() * alpha);

        if (pose.cut() > UnfoldGeometry.CLOSED_APERTURE_EPSILON) {
            double startDeg = -Math.toDegrees(pose.axis() + pose.cut());
            double lengthDeg = -Math.toDegrees(TAU - 2.0 * pose.cut());
            gc.beginPath();
            gc.moveTo(0.0, 0.0);
            gc.arc(0.0, 0.0, 4.0, 4.0, startDeg, lengthDeg);
            gc.closePath();
            gc.clip();
        }

        traceShape(gc, morphology.bodyShape(), 0.0, 0.0, 1.0, pose.bodyX(), pose.bodyY());
        gc.setFill(fill);
        gc.fill();
        gc.restore();
    }

    private static void drawSurface(
        GraphicsContext gc,
        CompanionMorphology morphology,
        CompanionGesture gesture,
        CompanionPose pose,
        UnfoldQuadrant quadrant,
        UnfoldGeometry.SurfaceFrame frame,
        double r,
        double cx,
        double cy,
        String briefMessage
    ) {
        Color fill = morphology.bodyColor();
        Color accent = morphology.pupilColor();
        Color ink = morphology.contrastInkColor();

        if (gesture == CompanionGesture.COMMUNICATE) {
            if (pose.extension() < UnfoldGeometry.EXTENSION_EPSILON || frame.briefReach() <= 1.0) {
                return;
            }
            double reach = frame.briefReach();
            double band = frame.briefBandHeight();
            double farX = cx + quadrant.dirX() * reach;
            double farY = cy + (quadrant.dirY() < 0 ? -band : band);
            double tip = Math.min(BRIEF_ACCENT_MAX_TIP, reach * BRIEF_ACCENT_TIP_RATIO);
            double tipX = farX - quadrant.dirX() * tip;

            gc.setFill(fill);
            gc.fillPolygon(
                new double[] { cx, farX, farX, cx },
                new double[] { cy, cy, farY, farY },
                4
            );
            gc.setFill(accent);
            gc.fillPolygon(
                new double[] { farX, farX, tipX },
                new double[] { cy, farY, farY },
                3
            );

            double textAlpha = CompanionPose.smooth(pose.info());
            if (textAlpha > 0.01 && reach > 96.0 && briefMessage != null && !briefMessage.isBlank()) {
                gc.save();
                gc.setGlobalAlpha(gc.getGlobalAlpha() * textAlpha);
                gc.setFill(ink);
                gc.setFont(Font.font("System", FontWeight.BOLD, 12.0));
                gc.setFontSmoothingType(FontSmoothingType.GRAY);
                gc.setTextBaseline(VPos.CENTER);
                double midY = (cy + farY) * 0.5;
                double maxTextWidth = Math.max(20.0, reach - tip - 24.0);
                if (quadrant.dirX() < 0) {
                    gc.setTextAlign(TextAlignment.LEFT);
                    gc.fillText(briefMessage, farX + tip + 8.0, midY, maxTextWidth);
                } else {
                    gc.setTextAlign(TextAlignment.LEFT);
                    gc.fillText(briefMessage, cx + 12.0, midY, maxTextWidth);
                }
                gc.restore();
            }
            return;
        }

        if (pose.cut() <= UnfoldGeometry.CLOSED_APERTURE_EPSILON) {
            return;
        }

        double a1 = pose.axis() - pose.cut();
        double a2 = pose.axis() + pose.cut();
        double ux = Math.cos(a1);
        double uy = Math.sin(a1);
        double vx = Math.cos(a2);
        double vy = Math.sin(a2);

        double lenA = quadrant.isHorizontalAngleFirst() ? frame.currentLengthX() : frame.currentLengthY();
        double lenB = quadrant.isHorizontalAngleFirst() ? frame.currentLengthY() : frame.currentLengthX();

        double ax = snapNearInteger(cx + ux * lenA);
        double ay = snapNearInteger(cy + uy * lenA);
        double bx = snapNearInteger(cx + vx * lenB);
        double by = snapNearInteger(cy + vy * lenB);
        double fx = snapNearInteger(cx + ux * lenA + vx * lenB);
        double fy = snapNearInteger(cy + uy * lenA + vy * lenB);

        gc.setFill(fill);
        gc.fillPolygon(
            new double[] { cx, ax, fx, bx },
            new double[] { cy, ay, fy, by },
            4
        );

        // Constructivist far-corner accent wedge kept crisp and clear of interactive rows/scrollbars.
        double wedge = Math.min(26.0, Math.min(lenA * 0.12, lenB * 0.16));
        if (wedge > 2.0) {
            double w1x = cx + ux * (lenA - wedge) + vx * lenB;
            double w1y = cy + uy * (lenA - wedge) + vy * lenB;
            double w2x = cx + ux * lenA + vx * (lenB - wedge);
            double w2y = cy + uy * lenA + vy * (lenB - wedge);
            gc.setFill(accent);
            gc.fillPolygon(
                new double[] { fx, w1x, w2x },
                new double[] { fy, w1y, w2y },
                3
            );
        }
    }

    private static void clipEyelidHalfPlane(GraphicsContext gc, double value, double edge, double slope) {
        gc.beginPath();
        gc.moveTo(-4.0, value - 4.0 * slope);
        gc.lineTo(4.0, value + 4.0 * slope);
        gc.lineTo(4.0, edge);
        gc.lineTo(-4.0, edge);
        gc.closePath();
        gc.clip();
    }

    private static final double SQUARE_CORNER_RATIO = 0.22;
    private static final double POLYGON_CORNER_RATIO = 0.20;

    /** Traces one of the four accepted geometric shapes onto {@code gc}'s current path. */
    static void traceShape(
        GraphicsContext gc,
        CompanionShape shape,
        double x,
        double y,
        double r,
        double sx,
        double sy
    ) {
        gc.beginPath();
        switch (shape) {
            case CIRCLE -> gc.arc(x, y, r * sx, r * sy, 0.0, 360.0);
            case SQUARE -> {
                double hw = r * 0.85 * sx;
                double hh = r * 0.85 * sy;
                double[] xs = { x - hw, x + hw, x + hw, x - hw };
                double[] ys = { y - hh, y - hh, y + hh, y + hh };
                traceRoundedPolygon(gc, xs, ys, SQUARE_CORNER_RATIO);
            }
            case DIAMOND -> traceRegularRoundedPolygon(gc, x, y, r, sx, sy, 4, -Math.PI * 0.5);
            case HEX -> traceRegularRoundedPolygon(gc, x, y, r, sx, sy, 6, 0.0);
        }
    }

    private static void traceRegularRoundedPolygon(
        GraphicsContext gc,
        double x,
        double y,
        double r,
        double sx,
        double sy,
        int sides,
        double angleOffset
    ) {
        double[] xs = new double[sides];
        double[] ys = new double[sides];
        for (int i = 0; i < sides; i++) {
            double a = angleOffset + TAU * i / sides;
            xs[i] = x + r * sx * Math.cos(a);
            ys[i] = y + r * sy * Math.sin(a);
        }
        traceRoundedPolygon(gc, xs, ys, POLYGON_CORNER_RATIO);
    }

    private static void traceRoundedPolygon(GraphicsContext gc, double[] xs, double[] ys, double cornerRatio) {
        int n = xs.length;
        double f = Math.max(0.0, Math.min(0.45, cornerRatio));
        for (int i = 0; i < n; i++) {
            int prev = (i - 1 + n) % n;
            int next = (i + 1) % n;
            double inX = xs[i] + (xs[prev] - xs[i]) * f;
            double inY = ys[i] + (ys[prev] - ys[i]) * f;
            double outX = xs[i] + (xs[next] - xs[i]) * f;
            double outY = ys[i] + (ys[next] - ys[i]) * f;
            if (i == 0) {
                gc.moveTo(inX, inY);
            } else {
                gc.lineTo(inX, inY);
            }
            gc.quadraticCurveTo(xs[i], ys[i], outX, outY);
        }
        gc.closePath();
    }

    private static double snapNearInteger(double value) {
        double rounded = Math.rint(value);
        return Math.abs(value - rounded) <= 1e-6 ? rounded : value;
    }
}
