package escoria.companion;

import java.util.Objects;
import javafx.geometry.Rectangle2D;

/**
 * Pure deterministic geometry for the Companion's radial unfolding, brief communication band,
 * and corner-anchored {@link StageBounds} keeping {@code (stageX + centerX, stageY + centerY)}
 * invariant at {@code (anchorScreenX, anchorScreenY)} without clipping shadows or bounce.
 */
public final class UnfoldGeometry {
    public static final double DEFAULT_PADDING = 16.0;
    public static final double CLOSED_APERTURE_EPSILON = 0.0005;
    public static final double EXTENSION_EPSILON = 0.001;

    public static final double MENU_PANEL_WIDTH = 300.0;
    public static final double MENU_PANEL_HEIGHT = 248.0;
    public static final double SEARCH_PANEL_WIDTH = 300.0;
    public static final double SEARCH_PANEL_HEIGHT = 248.0;
    public static final double PRESENT_PANEL_WIDTH = 340.0;
    public static final double PRESENT_PANEL_HEIGHT = 270.0;
    public static final double COMMUNICATE_PANEL_WIDTH = 260.0;
    public static final double COMMUNICATE_MAX_BAND_HEIGHT = 38.0;

    private static final double MAX_BOB_MARGIN_RATIO = 0.14;
    private static final double BRIEF_BAND_RATIO = 0.28;
    private static final double BRIEF_ACCENT_MAX_TIP = 42.0;
    private static final double BRIEF_ACCENT_TIP_RATIO = 0.24;
    private static final double RADIAL_CONTENT_INSET = 12.0;
    private static final double CREATURE_CORNER_BOTTOM_CLEARANCE = 22.0;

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

    /** Complete Stage bounds and surface/content geometry for a Companion gesture frame. */
    public record SurfaceFrame(
        StageBounds stageBounds,
        double panelWidth,
        double panelHeight,
        double currentLengthX,
        double currentLengthY,
        Rectangle2D contentBounds,
        boolean briefFacet,
        double briefReach,
        double briefBandHeight
    ) {
    }

    private UnfoldGeometry() {
    }

    /** Default target panel width for {@code gesture} (0 for non-surface gestures). */
    public static double defaultPanelWidth(CompanionGesture gesture) {
        Objects.requireNonNull(gesture, "gesture");
        return switch (gesture) {
            case COMMUNICATE -> COMMUNICATE_PANEL_WIDTH;
            case MENU -> MENU_PANEL_WIDTH;
            case SEARCH -> SEARCH_PANEL_WIDTH;
            case PRESENT -> PRESENT_PANEL_WIDTH;
            default -> 0.0;
        };
    }

    /** Default target panel height for {@code gesture} (0 for non-surface gestures). */
    public static double defaultPanelHeight(CompanionGesture gesture) {
        Objects.requireNonNull(gesture, "gesture");
        return switch (gesture) {
            case COMMUNICATE -> COMMUNICATE_MAX_BAND_HEIGHT;
            case MENU -> MENU_PANEL_HEIGHT;
            case SEARCH -> SEARCH_PANEL_HEIGHT;
            case PRESENT -> PRESENT_PANEL_HEIGHT;
            default -> 0.0;
        };
    }

    /** Computes a {@link SurfaceFrame} using default panel dimensions and {@link #DEFAULT_PADDING}. */
    public static SurfaceFrame compute(
        CompanionMorphology morphology,
        CompanionGesture gesture,
        CompanionPose pose,
        UnfoldQuadrant quadrant,
        double anchorScreenX,
        double anchorScreenY
    ) {
        return compute(
            morphology,
            gesture,
            pose,
            quadrant,
            anchorScreenX,
            anchorScreenY,
            defaultPanelWidth(gesture),
            defaultPanelHeight(gesture),
            DEFAULT_PADDING
        );
    }

    /** Computes a {@link SurfaceFrame} using default panel dimensions and explicit {@code padding}. */
    public static SurfaceFrame compute(
        CompanionMorphology morphology,
        CompanionGesture gesture,
        CompanionPose pose,
        UnfoldQuadrant quadrant,
        double anchorScreenX,
        double anchorScreenY,
        double padding
    ) {
        return compute(
            morphology,
            gesture,
            pose,
            quadrant,
            anchorScreenX,
            anchorScreenY,
            defaultPanelWidth(gesture),
            defaultPanelHeight(gesture),
            padding
        );
    }

    /**
     * Computes a stable stage envelope covering both retracted creature motion (shadow offsets and
     * peak bounce) and the maximum unfolded surface in {@code quadrant}. Keeping the transparent
     * Stage at this fixed envelope during unfolding/retraction prevents Windows DWM reposition
     * flicker because {@code stageX/stageY/stageWidth/stageHeight} and {@code (centerX, centerY)}
     * never mutate mid-animation.
     */
    public static StageBounds envelopeBounds(
        CompanionMorphology morphology,
        UnfoldQuadrant quadrant,
        double anchorScreenX,
        double anchorScreenY,
        double maxPanelWidth,
        double maxPanelHeight,
        double padding
    ) {
        CompanionPose fullOpen = CompanionPose.evaluateForQuadrant(CompanionGesture.PRESENT, 1.0, quadrant);
        return compute(
            morphology,
            CompanionGesture.PRESENT,
            fullOpen,
            quadrant,
            anchorScreenX,
            anchorScreenY,
            maxPanelWidth,
            maxPanelHeight,
            padding
        ).stageBounds();
    }

    /** Computes the full {@link StageBounds} and unfolded surface/content geometry. */
    public static SurfaceFrame compute(
        CompanionMorphology morphology,
        CompanionGesture gesture,
        CompanionPose pose,
        UnfoldQuadrant quadrant,
        double anchorScreenX,
        double anchorScreenY,
        double panelWidth,
        double panelHeight,
        double padding
    ) {
        return compute(
            morphology,
            gesture,
            pose,
            quadrant,
            anchorScreenX,
            anchorScreenY,
            panelWidth,
            panelHeight,
            padding,
            null
        );
    }

    /**
     * Computes a {@link SurfaceFrame}, optionally anchored inside a pre-sized {@code fixedStageBounds}
     * envelope so the creature center and Stage dimensions stay invariant during animation.
     */
    public static SurfaceFrame compute(
        CompanionMorphology morphology,
        CompanionGesture gesture,
        CompanionPose pose,
        UnfoldQuadrant quadrant,
        double anchorScreenX,
        double anchorScreenY,
        double panelWidth,
        double panelHeight,
        double padding,
        StageBounds fixedStageBounds
    ) {
        Objects.requireNonNull(morphology, "morphology");
        Objects.requireNonNull(gesture, "gesture");
        Objects.requireNonNull(pose, "pose");
        Objects.requireNonNull(quadrant, "quadrant");
        requireFinite(anchorScreenX, "anchorScreenX");
        requireFinite(anchorScreenY, "anchorScreenY");
        requireNonNegativeFinite(panelWidth, "panelWidth");
        requireNonNegativeFinite(panelHeight, "panelHeight");
        requireNonNegativeFinite(padding, "padding");

        double r = morphology.radius();
        double rx = r * Math.max(1.0, Math.abs(pose.bodyX()));
        double ry = r * Math.max(1.0, Math.abs(pose.bodyY()));
        double cos = Math.cos(pose.roll());
        double sin = Math.sin(pose.roll());
        double bodyHalfW = Math.max(
            Math.hypot(rx * cos, ry * sin),
            0.85 * (rx * Math.abs(cos) + ry * Math.abs(sin))
        );
        double bodyHalfH = Math.max(
            Math.hypot(rx * sin, ry * cos),
            0.85 * (rx * Math.abs(sin) + ry * Math.abs(cos))
        );

        double shadowDx = Math.abs(morphology.shadowOffsetX()) * r;
        double shadowDy = Math.abs(morphology.shadowOffsetY()) * r;
        double bobMargin = Math.max(MAX_BOB_MARGIN_RATIO * r, Math.abs(pose.bob()) * r);

        double minX = -(bodyHalfW + shadowDx);
        double maxX = bodyHalfW + shadowDx;
        double minY = -(bodyHalfH + shadowDy + bobMargin);
        double maxY = bodyHalfH + shadowDy + bobMargin;

        boolean briefFacet = gesture == CompanionGesture.COMMUNICATE;
        boolean radialPanel = gesture.isRadialPanel();

        double currentLengthX = r;
        double currentLengthY = r;
        double briefReach = 0.0;
        double briefBandHeight = 0.0;
        double relAx = 0.0;
        double relAy = 0.0;
        double relBx = 0.0;
        double relBy = 0.0;
        double relFx = 0.0;
        double relFy = 0.0;
        boolean radialOpen = false;

        if (briefFacet) {
            if (pose.extension() > EXTENSION_EPSILON) {
                double maxReach = Math.max(r, panelWidth);
                briefReach = CompanionPose.mix(r, maxReach, pose.extension());
                briefBandHeight = Math.min(COMMUNICATE_MAX_BAND_HEIGHT, briefReach * BRIEF_BAND_RATIO)
                    * CompanionPose.smooth(pose.extension());
                currentLengthX = briefReach;
                currentLengthY = briefBandHeight;

                double bandEndX = quadrant.dirX() * briefReach;
                double bandEndY = quadrant.dirY() < 0 ? -briefBandHeight : briefBandHeight;
                minX = Math.min(minX, Math.min(0.0, bandEndX));
                maxX = Math.max(maxX, Math.max(0.0, bandEndX));
                minY = Math.min(minY, Math.min(0.0, bandEndY));
                maxY = Math.max(maxY, Math.max(0.0, bandEndY));
            }
        } else if (radialPanel) {
            double maxL = Math.max(r, panelWidth);
            double maxH = Math.max(r, panelHeight);
            currentLengthX = CompanionPose.mix(r, maxL, pose.extension());
            currentLengthY = CompanionPose.mix(r, maxH, pose.extension());

            if (pose.cut() > CLOSED_APERTURE_EPSILON) {
                radialOpen = true;
                double a1 = pose.axis() - pose.cut();
                double a2 = pose.axis() + pose.cut();
                double lenA = quadrant.isHorizontalAngleFirst() ? currentLengthX : currentLengthY;
                double lenB = quadrant.isHorizontalAngleFirst() ? currentLengthY : currentLengthX;

                relAx = Math.cos(a1) * lenA;
                relAy = Math.sin(a1) * lenA;
                relBx = Math.cos(a2) * lenB;
                relBy = Math.sin(a2) * lenB;
                relFx = relAx + relBx;
                relFy = relAy + relBy;

                minX = Math.min(minX, Math.min(relAx, Math.min(relBx, relFx)));
                maxX = Math.max(maxX, Math.max(relAx, Math.max(relBx, relFx)));
                minY = Math.min(minY, Math.min(relAy, Math.min(relBy, relFy)));
                maxY = Math.max(maxY, Math.max(relAy, Math.max(relBy, relFy)));
            }
        }

        StageBounds stageBounds;
        double centerX;
        double centerY;
        if (fixedStageBounds != null) {
            centerX = fixedStageBounds.centerX();
            centerY = fixedStageBounds.centerY();
            stageBounds = new StageBounds(
                anchorScreenX - centerX,
                anchorScreenY - centerY,
                fixedStageBounds.stageWidth(),
                fixedStageBounds.stageHeight(),
                centerX,
                centerY
            );
        } else {
            double localMinX = Math.floor(minX - padding);
            double localMaxX = Math.ceil(maxX + padding);
            double localMinY = Math.floor(minY - padding);
            double localMaxY = Math.ceil(maxY + padding);

            double stageWidth = localMaxX - localMinX;
            double stageHeight = localMaxY - localMinY;
            centerX = -localMinX;
            centerY = -localMinY;
            double stageX = anchorScreenX - centerX;
            double stageY = anchorScreenY - centerY;
            stageBounds = new StageBounds(stageX, stageY, stageWidth, stageHeight, centerX, centerY);
        }

        Rectangle2D contentBounds;
        if (briefFacet && briefReach > 0.0 && briefBandHeight > 0.0) {
            contentBounds = computeBriefContentBounds(quadrant, centerX, centerY, briefReach, briefBandHeight);
        } else if (radialOpen) {
            double surfMinX = Math.min(
                Math.min(centerX, centerX + relAx),
                Math.min(centerX + relBx, centerX + relFx)
            );
            double surfMaxX = Math.max(
                Math.max(centerX, centerX + relAx),
                Math.max(centerX + relBx, centerX + relFx)
            );
            double surfMinY = Math.min(
                Math.min(centerY, centerY + relAy),
                Math.min(centerY + relBy, centerY + relFy)
            );
            double surfMaxY = Math.max(
                Math.max(centerY, centerY + relAy),
                Math.max(centerY + relBy, centerY + relFy)
            );
            var surfaceBounds = new Rectangle2D(
                surfMinX,
                surfMinY,
                Math.max(0.0, surfMaxX - surfMinX),
                Math.max(0.0, surfMaxY - surfMinY)
            );
            contentBounds = computeRadialContentBounds(quadrant, centerX, centerY, r, surfaceBounds);
        } else {
            contentBounds = new Rectangle2D(centerX, centerY, 0.0, 0.0);
        }

        return new SurfaceFrame(
            stageBounds,
            panelWidth,
            panelHeight,
            currentLengthX,
            currentLengthY,
            contentBounds,
            briefFacet,
            briefReach,
            briefBandHeight
        );
    }

    /** Convenience helper returning only the corner-anchored {@link StageBounds}. */
    public static StageBounds stageBounds(
        CompanionMorphology morphology,
        CompanionGesture gesture,
        CompanionPose pose,
        UnfoldQuadrant quadrant,
        double anchorScreenX,
        double anchorScreenY
    ) {
        return compute(morphology, gesture, pose, quadrant, anchorScreenX, anchorScreenY).stageBounds();
    }

    /** Convenience helper returning only the corner-anchored {@link StageBounds}. */
    public static StageBounds stageBounds(
        CompanionMorphology morphology,
        CompanionGesture gesture,
        CompanionPose pose,
        UnfoldQuadrant quadrant,
        double anchorScreenX,
        double anchorScreenY,
        double panelWidth,
        double panelHeight,
        double padding
    ) {
        return compute(
            morphology,
            gesture,
            pose,
            quadrant,
            anchorScreenX,
            anchorScreenY,
            panelWidth,
            panelHeight,
            padding
        ).stageBounds();
    }

    private static Rectangle2D computeBriefContentBounds(
        UnfoldQuadrant quadrant,
        double centerX,
        double centerY,
        double briefReach,
        double briefBandHeight
    ) {
        double bandMinX = quadrant.dirX() < 0 ? centerX - briefReach : centerX;
        double bandMaxX = quadrant.dirX() < 0 ? centerX : centerX + briefReach;
        double bandMinY = quadrant.dirY() < 0 ? centerY - briefBandHeight : centerY;
        double bandMaxY = quadrant.dirY() < 0 ? centerY : centerY + briefBandHeight;

        double accentTipInset = Math.min(BRIEF_ACCENT_MAX_TIP, briefReach * BRIEF_ACCENT_TIP_RATIO) + 8.0;
        double bodyEndInset = 12.0;
        double cMinX = quadrant.dirX() < 0 ? bandMinX + accentTipInset : bandMinX + bodyEndInset;
        double cMaxX = quadrant.dirX() < 0 ? bandMaxX - bodyEndInset : bandMaxX - accentTipInset;
        double cMinY = bandMinY + 4.0;
        double cMaxY = bandMaxY - 4.0;
        return rectFromBounds(cMinX, cMinY, cMaxX, cMaxY);
    }

    private static Rectangle2D computeRadialContentBounds(
        UnfoldQuadrant quadrant,
        double centerX,
        double centerY,
        double r,
        Rectangle2D surfaceBounds
    ) {
        double cMinX = quadrant.dirX() < 0
            ? surfaceBounds.getMinX() + RADIAL_CONTENT_INSET
            : centerX + RADIAL_CONTENT_INSET;
        double cMaxX = quadrant.dirX() < 0
            ? centerX - RADIAL_CONTENT_INSET
            : surfaceBounds.getMaxX() - RADIAL_CONTENT_INSET;
        double cMinY = quadrant.dirY() < 0
            ? surfaceBounds.getMinY() + RADIAL_CONTENT_INSET
            : centerY + RADIAL_CONTENT_INSET;
        double cMaxY = quadrant.dirY() < 0
            ? centerY - CREATURE_CORNER_BOTTOM_CLEARANCE
            : surfaceBounds.getMaxY() - RADIAL_CONTENT_INSET;
        return rectFromBounds(cMinX, cMinY, cMaxX, cMaxY);
    }

    private static Rectangle2D rectFromBounds(double minX, double minY, double maxX, double maxY) {
        double width = Math.max(0.0, maxX - minX);
        double height = Math.max(0.0, maxY - minY);
        if (width == 0.0 || height == 0.0) {
            return new Rectangle2D(minX, minY, 0.0, 0.0);
        }
        return new Rectangle2D(minX, minY, width, height);
    }

    private static void requireFinite(double value, String name) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite, got " + value);
        }
    }

    private static void requireNonNegativeFinite(double value, String name) {
        if (!Double.isFinite(value) || value < 0.0) {
            throw new IllegalArgumentException(name + " must be finite and >= 0, got " + value);
        }
    }
}
