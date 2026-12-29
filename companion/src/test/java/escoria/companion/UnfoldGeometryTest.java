package escoria.companion;

import escoria.companion.UnfoldGeometry.StageBounds;
import escoria.companion.UnfoldGeometry.SurfaceFrame;
import java.util.List;
import javafx.geometry.Rectangle2D;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnfoldGeometryTest {

    @Test
    void anchorRemainsInvariantAcrossAllQuadrantsSurfaceGesturesAndPhases() {
        double anchorX = 960.0;
        double anchorY = 540.0;
        double[] phases = {0.0, 0.25, 0.5, 0.75, 1.0};
        List<CompanionGesture> surfaceGestures = List.of(
            CompanionGesture.PRESENT,
            CompanionGesture.MENU,
            CompanionGesture.SEARCH,
            CompanionGesture.COMMUNICATE
        );

        CompanionMorphology morphology = CompanionMorphology.DEFAULT
            .withBodyScale(1.2)
            .withShadowOffset(-0.12, 0.15);

        for (UnfoldQuadrant quadrant : UnfoldQuadrant.values()) {
            for (CompanionGesture gesture : surfaceGestures) {
                for (double phase : phases) {
                    CompanionPose pose = CompanionPose.evaluateForQuadrant(gesture, phase, quadrant);
                    SurfaceFrame frame = UnfoldGeometry.compute(
                        morphology, gesture, pose, quadrant, anchorX, anchorY
                    );
                    StageBounds bounds = frame.stageBounds();
                    assertEquals(
                        anchorX,
                        bounds.stageX() + bounds.centerX(),
                        1e-9,
                        "X anchor drift for " + gesture + " " + quadrant + " t=" + phase
                    );
                    assertEquals(
                        anchorY,
                        bounds.stageY() + bounds.centerY(),
                        1e-9,
                        "Y anchor drift for " + gesture + " " + quadrant + " t=" + phase
                    );
                    assertTrue(bounds.stageWidth() > 0.0);
                    assertTrue(bounds.stageHeight() > 0.0);
                }
            }
        }
    }

    @Test
    void stageBoundsIncludeShadowOffsetsAndBobClearanceWithoutClipping() {
        double padding = UnfoldGeometry.DEFAULT_PADDING;
        CompanionMorphology morphology = CompanionMorphology.DEFAULT
            .withBodyScale(1.25)
            .withShadowOffset(-0.25, 0.25);
        double r = morphology.radius();

        CompanionPose pressPose = CompanionPose.evaluate(CompanionGesture.PRESS, 0.5);
        SurfaceFrame pressFrame = UnfoldGeometry.compute(
            morphology, CompanionGesture.PRESS, pressPose, UnfoldQuadrant.UP_LEFT, 500.0, 500.0
        );
        StageBounds pressBounds = pressFrame.stageBounds();

        double minShadowDx = Math.abs(morphology.shadowOffsetX()) * r;
        double minShadowDy = Math.abs(morphology.shadowOffsetY()) * r;
        double expectedBodyHalfW = r * Math.max(1.0, Math.abs(pressPose.bodyX()));
        double expectedBodyHalfH = r * Math.max(1.0, Math.abs(pressPose.bodyY()));
        double expectedBobMargin = Math.max(0.14 * r, Math.abs(pressPose.bob()) * r);

        assertTrue(pressBounds.centerX() >= expectedBodyHalfW + minShadowDx + padding - 1e-9);
        assertTrue((pressBounds.stageWidth() - pressBounds.centerX()) >= expectedBodyHalfW + minShadowDx + padding - 1e-9);
        assertTrue(pressBounds.centerY() >= expectedBodyHalfH + minShadowDy + expectedBobMargin + padding - 1e-9);
        assertTrue((pressBounds.stageHeight() - pressBounds.centerY()) >= expectedBodyHalfH + minShadowDy + expectedBobMargin + padding - 1e-9);

        // Retracted surface has larger bounds with shadow than without shadow
        CompanionMorphology noShadow = morphology.withShadowOffset(0.0, 0.0);
        StageBounds noShadowBounds = UnfoldGeometry.stageBounds(
            noShadow, CompanionGesture.IDLE, CompanionPose.NEUTRAL, UnfoldQuadrant.DOWN_RIGHT, 500.0, 500.0
        );
        StageBounds withShadowBounds = UnfoldGeometry.stageBounds(
            morphology, CompanionGesture.IDLE, CompanionPose.NEUTRAL, UnfoldQuadrant.DOWN_RIGHT, 500.0, 500.0
        );
        assertTrue(withShadowBounds.stageWidth() > noShadowBounds.stageWidth());
        assertTrue(withShadowBounds.stageHeight() > noShadowBounds.stageHeight());
    }

    @Test
    void quadrantSelectionMapsScreenPointsAcrossAllFourQuadrants() {
        var screen = new Rectangle2D(0.0, 0.0, 1920.0, 1080.0);

        assertEquals(UnfoldQuadrant.DOWN_RIGHT, UnfoldQuadrant.forScreenPoint(120.0, 120.0, screen));
        assertEquals(UnfoldQuadrant.DOWN_LEFT, UnfoldQuadrant.forScreenPoint(1800.0, 120.0, screen));
        assertEquals(UnfoldQuadrant.UP_RIGHT, UnfoldQuadrant.forScreenPoint(120.0, 960.0, screen));
        assertEquals(UnfoldQuadrant.UP_LEFT, UnfoldQuadrant.forScreenPoint(1800.0, 960.0, screen));
    }

    @Test
    void windowsMonitorResolutionUsesExactSameMonitorGeometryAndUnambiguousPlatformMatch() {
        var primary = new WindowDetector.ScreenGeometry(0.0, 0.0, 1920.0, 1080.0, 0.0, 0.0, 1920.0, 1040.0, 1.0, 1.0);
        var secondary = new WindowDetector.ScreenGeometry(1920.0, 0.0, 1706.67, 960.0, 1920.0, 0.0, 1706.67, 920.0, 1.5, 1.5);
        var primaryNative = new WindowsWindowDetector.NativeMonitor(0, 0, 1920, 1080, 1.0, 1.0);
        var secondaryNative = new WindowsWindowDetector.NativeMonitor(1920, 0, 4480, 1440, 1.5, 1.5);

        // Same monitor right-edge corner stays on cursorScreen without spilling onto adjacent monitor.
        var sameEdge = WindowsWindowDetector.resolveCornerWithMonitors(
            1800.0, 200.0, 1800, 200, 1920, 200,
            primary, List.of(primary, secondary), primaryNative, primaryNative
        );
        assertEquals(primary, sameEdge.screen());
        assertEquals(1920.0, sameEdge.x(), 1e-6);
        assertEquals(200.0, sameEdge.y(), 1e-6);

        // Cross-monitor corner with unique physical size/scale/side resolves cleanly to secondary screen.
        var crossUnique = WindowsWindowDetector.resolveCornerWithMonitors(
            1800.0, 200.0, 1800, 200, 2220, 300,
            primary, List.of(primary, secondary), primaryNative, secondaryNative
        );
        assertEquals(secondary, crossUnique.screen());
        assertEquals(1920.0 + (2220 - 1920) / 1.5, crossUnique.x(), 1e-6);
        assertEquals(0.0 + 300 / 1.5, crossUnique.y(), 1e-6);

        // Ambiguous identical screens on the same side fall back to linear DPI projection rather than guessing.
        var rightA = new WindowDetector.ScreenGeometry(1920.0, 0.0, 1920.0, 1080.0, 1920.0, 0.0, 1920.0, 1040.0, 1.0, 1.0);
        var rightB = new WindowDetector.ScreenGeometry(3840.0, 0.0, 1920.0, 1080.0, 3840.0, 0.0, 1920.0, 1040.0, 1.0, 1.0);
        var farNative = new WindowsWindowDetector.NativeMonitor(3840, 0, 5760, 1080, 1.0, 1.0);
        var ambiguous = WindowsWindowDetector.resolveCornerWithMonitors(
            1800.0, 200.0, 1800, 200, 3900, 200,
            primary, List.of(primary, rightA, rightB), primaryNative, farNative
        );
        assertEquals(rightB, ambiguous.screen());
        assertEquals(3900.0, ambiguous.x(), 1e-6);
    }
}
