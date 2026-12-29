package escoria.companion;

import escoria.companion.CompanionSurfaceContent.Mode;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import java.awt.GraphicsEnvironment;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Polygon;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompanionSceneGraphTest {

    @BeforeAll
    static void initJavaFx() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "JavaFX requires a display");
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyStarted) {
            // Toolkit already initialized in this JVM.
        } catch (UnsupportedOperationException noDisplay) {
            Assumptions.abort("JavaFX display unavailable: " + noDisplay.getMessage());
        }
        Platform.setImplicitExit(false);
    }

    private static <T> T onFxThread(Supplier<T> action) {
        if (Platform.isFxApplicationThread()) {
            return action.get();
        }
        var future = new CompletableFuture<T>();
        Platform.runLater(() -> {
            try {
                future.complete(action.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            return future.get(15, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (java.util.concurrent.ExecutionException e) {
            throw new RuntimeException(e.getCause());
        } catch (java.util.concurrent.TimeoutException e) {
            throw new RuntimeException("Timed out waiting for FX thread", e);
        }
    }

    @Test
    void creatureViewLayerOrderMouseTransparencyAndHitShapeSwitching() {
        onFxThread(() -> {
            var view = new CompanionCreatureView();
            var content = new CompanionSurfaceContent();
            view.setContentNode(content);

            List<Node> children = view.getChildren();
            int backIdx = children.indexOf(view.getBackCanvas());
            int contentIdx = children.indexOf(content);
            int circleIdx = children.indexOf(view.getCreatureHitCircle());
            int squareIdx = children.indexOf(view.getCreatureHitSquare());
            int polyIdx = children.indexOf(view.getCreatureHitPolygon());
            int eyeIdx = children.indexOf(view.getEyeCanvas());

            assertTrue(backIdx >= 0 && backIdx < contentIdx);
            assertTrue(contentIdx < circleIdx);
            assertTrue(circleIdx < eyeIdx && squareIdx < eyeIdx && polyIdx < eyeIdx);
            assertTrue(view.getBackCanvas().isMouseTransparent());
            assertTrue(view.getEyeCanvas().isMouseTransparent());

            assertSame(view.getCreatureHitCircle(), view.getActiveCreatureHitNode());
            assertTrue(view.getCreatureHitCircle().isVisible());

            view.setMorphology(CompanionMorphology.DEFAULT.withBodyShape(CompanionShape.SQUARE));
            assertSame(view.getCreatureHitSquare(), view.getActiveCreatureHitNode());
            assertTrue(view.getCreatureHitSquare().isVisible());
            assertFalse(view.getCreatureHitCircle().isVisible());

            view.setMorphology(CompanionMorphology.DEFAULT.withBodyShape(CompanionShape.DIAMOND));
            assertSame(view.getCreatureHitPolygon(), view.getActiveCreatureHitNode());
            assertEquals(8, ((Polygon) view.getCreatureHitPolygon()).getPoints().size());

            view.setMorphology(CompanionMorphology.DEFAULT.withBodyShape(CompanionShape.HEX));
            assertSame(view.getCreatureHitPolygon(), view.getActiveCreatureHitNode());
            assertEquals(12, ((Polygon) view.getCreatureHitPolygon()).getPoints().size());
            var hex = (Polygon) view.getCreatureHitPolygon();
            var points = List.copyOf(hex.getPoints());
            var originalCenter = hex.localToParent(0, 0);
            view.setPose(CompanionGesture.SHUTDOWN, CompanionPose.evaluate(CompanionGesture.SHUTDOWN, 0.5));
            assertEquals(points, hex.getPoints());
            assertTrue(hex.localToParent(0, 0).getY() > originalCenter.getY());
            assertTrue(hex.contains(hex.parentToLocal(hex.localToParent(0, 0))));
            return null;
        });
    }

    @Test
    void unfoldedSurfaceRemainsOpaqueWithTranslucentCreature() {
        onFxThread(() -> {
            var view = new CompanionCreatureView();
            view.setCreatureOpacity(CompanionSettings.MIN_OPACITY);
            var animator = new CompanionAnimator(view);
            var params = new SnapshotParameters();
            params.setFill(Color.TRANSPARENT);
            var closed = view.getCurrentFrame().stageBounds();
            var body = view.getBackCanvas().snapshot(params, null).getPixelReader()
                .getColor((int) closed.centerX(), (int) closed.centerY());
            assertTrue(body.getOpacity() > 0.0 && body.getOpacity() < 1.0);

            animator.setImmediate(CompanionGesture.PRESENT, 1.0);
            var content = view.getCurrentFrame().contentBounds();
            var panel = view.getBackCanvas().snapshot(params, null).getPixelReader()
                .getColor((int) (content.getMinX() + content.getWidth() / 2.0),
                    (int) (content.getMinY() + content.getHeight() / 2.0));
            assertEquals(1.0, panel.getOpacity(), 0.01);
            return null;
        });
    }

    @Test
    void animatorDeterministicTransitionsForClickPressMenuAndCommunicate() {
        onFxThread(() -> {
            var view = new CompanionCreatureView();
            var animator = new CompanionAnimator(view);

            // CLICK one-shot returns to IDLE
            var clickDone = new AtomicBoolean(false);
            animator.playOnce(CompanionGesture.CLICK, 0.4, () -> clickDone.set(true));
            animator.step(0.15);
            assertEquals(CompanionGesture.CLICK, view.getGesture());
            assertFalse(clickDone.get());
            animator.step(0.30);
            assertTrue(clickDone.get());
            assertEquals(CompanionGesture.IDLE, view.getGesture());

            // PRESS hold reaches peak and releases cleanly
            animator.beginHold(CompanionGesture.PRESS);
            for (int i = 0; i < 6; i++) {
                animator.step(0.05);
            }
            assertEquals(CompanionGesture.PRESS, view.getGesture());
            assertTrue(view.getPose().bodyX() > 1.0);
            animator.endHold();
            for (int i = 0; i < 8; i++) {
                animator.step(0.05);
            }
            assertEquals(CompanionGesture.IDLE, view.getGesture());

            // MENU unfolds smoothly to open
            animator.openSurface(CompanionGesture.MENU);
            double prev = 0.0;
            for (int i = 0; i < 30; i++) {
                animator.step(0.05);
                assertTrue(animator.getSurfaceProgress() >= prev);
                prev = animator.getSurfaceProgress();
            }
            assertTrue(animator.isSurfaceOpen());
            animator.retractSurface();
            for (int i = 0; i < 40; i++) {
                animator.step(0.05);
            }
            assertTrue(animator.isSurfaceRetracted());

            // COMMUNICATE unfolds and auto-retracts after delay
            animator.openSurface(CompanionGesture.COMMUNICATE, 0.2);
            for (int i = 0; i < 60; i++) {
                animator.step(0.05);
            }
            assertTrue(animator.isSurfaceRetracted(), "COMMUNICATE should auto-retract after delay");
            assertEquals(CompanionGesture.IDLE, view.getGesture());
            return null;
        });
    }

    @Test
    void surfaceContentSwitchesModesPreservesDraftsAndUpdatesContrastInk() {
        onFxThread(() -> {
            var content = new CompanionSurfaceContent();
            var view = new CompanionCreatureView();
            view.setContentNode(content);
            new Scene(new Pane(view), 480, 420, Color.TRANSPARENT);

            for (Mode mode : Mode.values()) {
                content.setMode(mode);
                assertEquals(mode, content.getMode());
            }
            content.showOperationInputForm(
                new OperationDTO("escoria.routines.Demo", "Demo", "", null, null, List.of()),
                "Prompt",
                "val"
            );
            assertEquals(Mode.FORM, content.getMode());

            // Incremental UUID notification update preserves in-progress draft
            content.setMode(Mode.PRESENT);
            UUID noticeId = UUID.randomUUID();
            UUID questionId = UUID.randomUUID();
            var notice = new Notification(noticeId, UUID.randomUUID(), "Notice", false, Instant.now());
            var question = new Notification(questionId, UUID.randomUUID(), "Question?", true, Instant.now());
            var replies = new ArrayList<String>();

            content.updateNotifications(List.of(notice, question), (n, r) -> replies.add(r));
            assertEquals(2, content.messageCount());
            TextField draftField = findAll(content.noticesBox(), TextField.class).getFirst();
            draftField.setText("in-progress draft");

            content.updateNotifications(List.of(notice, question), (n, r) -> replies.add(r));
            assertEquals("in-progress draft", findAll(content.noticesBox(), TextField.class).getFirst().getText());

            findAll(content.noticesBox(), Button.class).stream()
                .filter(b -> "Send".equals(b.getText()))
                .findFirst()
                .orElseThrow()
                .fire();
            assertEquals(List.of("in-progress draft"), replies);

            // WCAG contrast ink CSS tokens update from light to dark body colour
            content.applyMorphologyTheme(CompanionMorphology.DEFAULT.withBodyColor("#DDD8C4"));
            assertTrue(content.getStyle().contains("-companion-ink: #151918"));

            content.applyMorphologyTheme(CompanionMorphology.DEFAULT.withBodyColor("#303736"));
            assertTrue(content.getStyle().contains("-companion-ink: #FFFFFF"));
            return null;
        });
    }

    @Test
    void tracksNearbyPointerAndShiftsAmbientGaze() {
        onFxThread(() -> {
            var view = new CompanionCreatureView(CompanionMorphology.DEFAULT, UnfoldQuadrant.UP_LEFT);
            var animator = new CompanionAnimator(view);

            // Pointer approaches to the lower-right of the creature: pupil steers right & down, eye widens slightly.
            animator.updatePointer(600, 560, 500, 500, CompanionMorphology.BASE_RADIUS);
            for (int i = 0; i < 30; i++) {
                animator.step(0.03);
            }
            CompanionPose rightDown = view.getPose();
            assertTrue(rightDown.px() > 0.15, "Expected pupil to look right toward pointer, got " + rightDown.px());
            assertTrue(rightDown.py() > 0.08, "Expected pupil to look down toward pointer, got " + rightDown.py());
            assertTrue(rightDown.esize() > 1.01, "Expected subtle eye widen when pointer is close");

            // Pointer moves to upper-left: gaze follows smoothly to negative X/Y.
            animator.updatePointer(410, 430, 500, 500, CompanionMorphology.BASE_RADIUS);
            for (int i = 0; i < 30; i++) {
                animator.step(0.03);
            }
            CompanionPose leftUp = view.getPose();
            assertTrue(leftUp.px() < -0.15, "Expected pupil to follow left, got " + leftUp.px());
            assertTrue(leftUp.py() < -0.08, "Expected pupil to follow up, got " + leftUp.py());

            // Pointer leaves far away: creature shifts through varied ambient glances instead of freezing.
            animator.updatePointer(1800, 100, 500, 500, CompanionMorphology.BASE_RADIUS);
            for (int i = 0; i < 80; i++) {
                animator.step(0.05);
            }
            CompanionPose firstAmbient = view.getPose();
            for (int i = 0; i < 90; i++) {
                animator.step(0.05);
            }
            CompanionPose laterAmbient = view.getPose();
            double delta = Math.hypot(laterAmbient.px() - firstAmbient.px(), laterAmbient.py() - firstAmbient.py());
            assertTrue(delta > 0.05, "Expected ambient gaze to shift naturally over time, delta=" + delta);
            return null;
        });
    }

    @Test
    void menuButtonsKeepExactHeightAndPositionOnHoverAndFocus() {
        onFxThread(() -> {
            var content = new CompanionSurfaceContent();
            content.setMode(Mode.MENU);
            var root = new Pane(content);
            var scene = new Scene(root, 320, 260, Color.TRANSPARENT);
            content.resizeRelocate(0, 0, 276, 214);
            root.applyCss();
            root.layout();

            List<Button> menuButtons = findAll(content, Button.class).stream()
                .filter(b -> b.getStyleClass().contains("companion-menu-item"))
                .toList();
            assertTrue(menuButtons.size() >= 4, "Expected compact menu buttons");

            var hover = PseudoClass.getPseudoClass("hover");
            var focused = PseudoClass.getPseudoClass("focused");

            double[] baseY = menuButtons.stream().mapToDouble(b -> b.getBoundsInParent().getMinY()).toArray();
            double[] baseH = menuButtons.stream().mapToDouble(Button::getHeight).toArray();

            for (int i = 0; i < menuButtons.size(); i++) {
                Button btn = menuButtons.get(i);
                btn.pseudoClassStateChanged(hover, true);
                root.applyCss();
                root.layout();
                assertEquals(baseH[i], btn.getHeight(), 1e-6, "Hover must not change button height: " + btn.getText());
                for (int j = 0; j < menuButtons.size(); j++) {
                    assertEquals(baseY[j], menuButtons.get(j).getBoundsInParent().getMinY(), 1e-6,
                        "Hover on " + btn.getText() + " must not shift sibling " + menuButtons.get(j).getText());
                }
                btn.pseudoClassStateChanged(hover, false);
                btn.pseudoClassStateChanged(focused, true);
                root.applyCss();
                root.layout();
                assertEquals(baseH[i], btn.getHeight(), 1e-6, "Focus must not change button height: " + btn.getText());
                btn.pseudoClassStateChanged(focused, false);
            }
            assertSame(scene, root.getScene());
            return null;
        });
    }

    @Test
    void scrollPanesDisableBlurryViewportCacheAcrossAllModes() {
        onFxThread(() -> {
            var content = new CompanionSurfaceContent();
            var root = new Pane(content);
            new Scene(root, 360, 360, Color.TRANSPARENT);
            content.resizeRelocate(0, 0, 316, 316);

            int checkedViewports = 0;
            for (Mode mode : List.of(Mode.MENU, Mode.PRESENT, Mode.APPEARANCE)) {
                content.setMode(mode);
                root.applyCss();
                root.layout();
                for (ScrollPane scroll : findAll(content, ScrollPane.class)) {
                    assertFalse(scroll.isCache(), "ScrollPane itself must not cache in " + mode);
                    Node viewport = scroll.lookup(".viewport");
                    assertTrue(viewport != null, "Expected ScrollPane viewport skin in " + mode);
                    assertFalse(viewport.isCache(), "ScrollPane viewport must disable bitmap cache in " + mode);
                    checkedViewports++;
                }
            }
            assertEquals(3, checkedViewports);
            return null;
        });
    }

    @Test
    void hiDpiCanvasScalesBackingBufferAndSnapsContentBoundsToWholePixels() {
        onFxThread(() -> {
            var view = new CompanionCreatureView(CompanionMorphology.DEFAULT, UnfoldQuadrant.UP_LEFT);
            var content = new CompanionSurfaceContent();
            view.setContentNode(content);
            var animator = new CompanionAnimator(view);
            animator.setImmediate(CompanionGesture.PRESENT, 1.0);

            double logicalW = Math.ceil(view.getCurrentFrame().stageBounds().stageWidth());
            double logicalH = Math.ceil(view.getCurrentFrame().stageBounds().stageHeight());
            assertEquals(Math.rint(view.getCurrentFrame().stageBounds().centerX()),
                view.getCurrentFrame().stageBounds().centerX(), 1e-9);
            assertEquals(Math.rint(view.getCurrentFrame().stageBounds().centerY()),
                view.getCurrentFrame().stageBounds().centerY(), 1e-9);

            assertEquals(Math.rint(content.getLayoutX()), content.getLayoutX(), 1e-9);
            assertEquals(Math.rint(content.getLayoutY()), content.getLayoutY(), 1e-9);
            assertEquals(Math.rint(content.getWidth()), content.getWidth(), 1e-9);
            assertEquals(Math.rint(content.getHeight()), content.getHeight(), 1e-9);

            view.setRenderScale(1.5, 1.5);
            assertEquals(Math.ceil(logicalW * 1.5), view.getBackCanvas().getWidth(), 0.5);
            assertEquals(Math.ceil(logicalH * 1.5), view.getBackCanvas().getHeight(), 0.5);
            assertEquals(Math.ceil(logicalW * 1.5), view.getEyeCanvas().getWidth(), 0.5);
            assertEquals(Math.ceil(logicalH * 1.5), view.getEyeCanvas().getHeight(), 0.5);
            assertEquals(logicalW, view.getBackCanvas().getBoundsInParent().getWidth(), 1.0);
            assertEquals(logicalH, view.getBackCanvas().getBoundsInParent().getHeight(), 1.0);
            return null;
        });
    }

    @Test
    void nativeWindowDetectorReportsMonitorAndDoubleClickAndRejectsInvalidRefresh() {
        onFxThread(() -> {
            double clickMs = WindowAssociation.doubleClickTimeMillis();
            assertTrue(clickMs > 0 && clickMs <= 5000, "Unexpected double click time: " + clickMs);

            var bogus = new WindowAssociation(0L, 0L, "Closed", "none.exe", 0, 0, 100, 100);
            assertTrue(bogus.refresh().isEmpty(), "Non-existent window handle must detach on refresh");

            if (WindowsWindowDetector.isSupported()) {
                var detector = new WindowsWindowDetector();
                var monitor = detector.monitorAt(0, 0);
                assertTrue(monitor.isPresent(), "Primary Windows monitor should be observable at origin");
                assertTrue(monitor.get().width() > 0 && monitor.get().height() > 0);
                assertTrue(monitor.get().scaleX() > 0 && monitor.get().scaleY() > 0);
            }

            var primary = javafx.stage.Screen.getPrimary();
            var primaryGeom = Companion.toScreenGeometry(primary);
            var vb = primary.getVisualBounds();
            var snapped = WindowsWindowDetector.resolveCornerWithMonitors(
                vb.getMinX() + 100, vb.getMinY() + 100,
                100, 100,
                (int) Math.round(100 + 50 * primary.getOutputScaleX()),
                (int) Math.round(100 + 40 * primary.getOutputScaleY()),
                primaryGeom, List.of(primaryGeom),
                null, null
            );
            assertEquals(vb.getMinX() + 150, snapped.x(), 1.5);
            assertEquals(vb.getMinY() + 140, snapped.y(), 1.5);
            return null;
        });
    }

    private static <T extends Node> List<T> findAll(Parent root, Class<T> type) {
        var found = new ArrayList<T>();
        for (Node child : root.getChildrenUnmodifiable()) {
            if (type.isInstance(child)) {
                found.add(type.cast(child));
            }
            if (child instanceof Parent nested) {
                found.addAll(findAll(nested, type));
            }
        }
        return found;
    }
}
