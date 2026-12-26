package escoria.companion;

import escoria.companion.CompanionMorphology.PupilShape;
import escoria.companion.UnfoldGeometry.StageBounds;
import escoria.companion.UnfoldGeometry.UnfoldFrame;
import escoria.protocol.Notification;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Background;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.Shape;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompanionSceneGraphTest {

    @BeforeAll
    static void initJavaFx() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyStarted) {
            // Toolkit already initialized in this JVM.
        } catch (UnsupportedOperationException noDisplay) {
            Assumptions.abort("JavaFX display unavailable in headless environment: " + noDisplay.getMessage());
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
    void creatureViewSwitchesCircleToArcAndPreservesScleraProportions() {
        onFxThread(() -> {
            CompanionMorphology morphology = CompanionMorphology.DEFAULT;
            var view = new CompanionCreatureView(morphology, SurfaceMode.FILLED, UnfoldQuadrant.UP_LEFT);
            view.setProgress(0.0);

            assertTrue(view.getBodyCircle().isVisible());
            assertFalse(view.getBodyArc().isVisible());
            assertFalse(view.getSurfaceGroup().isVisible());
            assertFalse(view.getAxesGroup().isVisible());

            // Sclera bounds span ~2 * (34/53) * R (must not be double-shrunk)
            double expectedDiameter = 2.0 * morphology.scleraRadius();
            Bounds scleraBounds = view.getScleraPath().getBoundsInLocal();
            assertEquals(expectedDiameter, scleraBounds.getWidth(), 0.5);
            assertEquals(expectedDiameter, scleraBounds.getHeight(), 0.5);

            for (double t : new double[] {0.15, 0.5, 1.0}) {
                view.setProgress(t);
                assertFalse(view.getBodyCircle().isVisible());
                assertTrue(view.getBodyArc().isVisible());
                assertTrue(view.getAxesGroup().isVisible());
            }
            return null;
        });
    }

    @Test
    void allPupilShapesPalettesAndSurfaceModesRenderWithoutExceptions() {
        onFxThread(() -> {
            var view = new CompanionCreatureView();
            var content = new CompanionSurfaceContent();
            view.setContentNode(content);
            var root = new Pane(view);
            new Scene(root, 480, 420, Color.TRANSPARENT);

            for (SurfaceMode mode : SurfaceMode.values()) {
                view.setSurfaceMode(mode);
                for (CompanionPalette palette : CompanionPalette.values()) {
                    content.applyPalette(palette);
                    for (PupilShape pupil : PupilShape.values()) {
                        view.setMorphology(CompanionMorphology.DEFAULT.withPalette(palette).withPupilShape(pupil));
                        for (double t : new double[] {0.0, 0.5, 1.0}) {
                            view.setProgress(t);
                            root.applyCss();
                            root.layout();
                            assertNotNull(view.getPupilNode());
                            assertTrue(view.getPupilNode().isVisible());
                            assertTrue(view.getScleraPath().getBoundsInLocal().getWidth() > 1.0);
                        }
                    }
                }
            }
            return null;
        });
    }

    @Test
    void unchangedAnchorAndProgressSettersDoNotRebuildGeometry() {
        onFxThread(() -> {
            var view = new CompanionCreatureView();
            view.setAnchorScreen(400.0, 300.0);
            int afterAnchor = view.geometryUpdateCount();

            view.setAnchorScreen(400.0, 300.0);
            view.setAnchorScreen(400.0 + 1e-7, 300.0 - 1e-7);
            view.setProgress(0.0);
            view.setStagePadding(UnfoldGeometry.DEFAULT_PADDING);
            assertEquals(afterAnchor, view.geometryUpdateCount(),
                "Redundant unchanged setters must not trigger geometry rebuilds");

            view.setProgress(0.35);
            assertEquals(afterAnchor + 1, view.geometryUpdateCount(),
                "A single progress step must rebuild geometry exactly once");
            return null;
        });
    }

    @Test
    void animatorReversesMidFlightFromUnfoldToRetractCleanly() throws Exception {
        var sawIntermediate = new AtomicBoolean(false);
        var reversedToZero = new CompletableFuture<Double>();
        var animatorRef = new AtomicReference<CompanionAnimator>();

        onFxThread(() -> {
            var view = new CompanionCreatureView();
            var animator = new CompanionAnimator(Duration.millis(120));
            view.bind(animator);
            animatorRef.set(animator);

            animator.setProgressImmediate(0.6);
            assertEquals(0.6, animator.getProgress(), 1e-6);

            animator.setProgressImmediate(0.0);
            assertTrue(animator.isRetracted());

            animator.progressProperty().addListener((obs, oldVal, newVal) -> {
                double p = newVal.doubleValue();
                if (!sawIntermediate.get() && p >= 0.25 && animator.isTargetUnfolded()) {
                    sawIntermediate.set(true);
                    animator.retract();
                } else if (sawIntermediate.get() && !animator.isTargetUnfolded() && p <= 1e-6) {
                    reversedToZero.complete(p);
                }
            });

            animator.unfold();
            return null;
        });

        try {
            double finalProgress = reversedToZero.get(5, TimeUnit.SECONDS);
            assertEquals(0.0, finalProgress, 1e-6);
            onFxThread(() -> {
                assertTrue(sawIntermediate.get(), "Expected mid-flight reversal from unfold to retract");
                assertTrue(animatorRef.get().isRetracted());
                assertFalse(animatorRef.get().isTargetUnfolded());
                return null;
            });
        } finally {
            onFxThread(() -> {
                if (animatorRef.get() != null) {
                    animatorRef.get().stop();
                }
                return null;
            });
        }
    }

    @Test
    void surfaceContentPreservesDraftsInvokesCallbacksAndRespectsVisibilityGate() {
        onFxThread(() -> {
            var content = new CompanionSurfaceContent();
            var view = new CompanionCreatureView(CompanionMorphology.DEFAULT, SurfaceMode.FILLED, UnfoldQuadrant.UP_LEFT);
            view.setContentNode(content);
            var scene = new Scene(new Pane(view), 480, 420, Color.TRANSPARENT);
            assertNotNull(scene);

            // Visibility and mouse transparency gate
            view.setProgress(0.0);
            assertFalse(content.isVisible());
            assertTrue(content.isMouseTransparent());

            view.setProgress(0.5);
            assertFalse(content.isVisible());
            assertTrue(content.isMouseTransparent());

            view.setProgress(1.0);
            assertTrue(content.isVisible());
            assertFalse(content.isMouseTransparent());

            view.setSurfaceMode(SurfaceMode.FRAMING);
            assertFalse(content.isVisible());
            assertTrue(content.isMouseTransparent());

            view.setSurfaceMode(SurfaceMode.STRIP);
            assertFalse(content.isVisible());
            assertTrue(content.isMouseTransparent());

            view.setSurfaceMode(SurfaceMode.FILLED);
            assertTrue(content.isVisible());
            assertFalse(content.isMouseTransparent());

            // Status & notifications with draft preservation
            content.setStatusText("Core connected");
            assertEquals("Core connected", content.statusLabel().getText());

            UUID noticeId = UUID.randomUUID();
            UUID questionId = UUID.randomUUID();
            var notice = new Notification(noticeId, UUID.randomUUID(), "One-way notice", false, Instant.now());
            var question = new Notification(questionId, UUID.randomUUID(), "Reply prompt", true, Instant.now());

            var responses = new ArrayList<String>();
            var respondedIds = new ArrayList<UUID>();
            content.updateNotifications(List.of(notice, question), (n, reply) -> {
                respondedIds.add(n.id());
                responses.add(reply);
            });
            assertEquals(2, content.messageCount());

            List<TextField> fields = findAll(content.noticesBox(), TextField.class);
            assertEquals(1, fields.size());
            fields.getFirst().setText("in-progress draft");

            // Subsequent poll containing the same UUID must preserve the draft TextField instance and text
            content.updateNotifications(List.of(notice, question), (n, reply) -> {
                respondedIds.add(n.id());
                responses.add(reply);
            });
            List<TextField> fieldsAfterPoll = findAll(content.noticesBox(), TextField.class);
            assertEquals(1, fieldsAfterPoll.size());
            assertEquals("in-progress draft", fieldsAfterPoll.getFirst().getText());

            // Fire Send and Dismiss buttons
            List<Button> buttons = findAll(content.noticesBox(), Button.class);
            Button dismissBtn = buttons.stream().filter(b -> "Dismiss".equals(b.getText())).findFirst().orElseThrow();
            Button sendBtn = buttons.stream().filter(b -> "Send".equals(b.getText())).findFirst().orElseThrow();

            sendBtn.fire();
            dismissBtn.fire();
            assertEquals(List.of(questionId, noticeId), respondedIds);
            assertEquals(2, responses.size());
            assertEquals("in-progress draft", responses.get(0));
            assertNull(responses.get(1));

            // Subsequent poll removing responded items clears them
            content.updateNotifications(List.of(), (n, reply) -> {});
            assertEquals(0, content.messageCount());

            // Everyday unfolded surface stays clean without appearance/expression dropdowns
            assertTrue(findAll(content, ComboBox.class).isEmpty());
            return null;
        });
    }

    @Test
    void creatureViewRebindingDetachesPreviousAnimatorListeners() {
        onFxThread(() -> {
            var view = new CompanionCreatureView();
            var animator1 = new CompanionAnimator();
            var animator2 = new CompanionAnimator();
            try {
                view.bind(animator1);
                animator1.setProgressImmediate(0.75);
                assertEquals(0.75, view.getProgress(), 1e-6);

                view.bind(animator2);
                assertEquals(0.0, view.getProgress(), 1e-6);

                // Mutating detached animator1 must no longer affect view
                animator1.setProgressImmediate(0.95);
                assertEquals(0.0, view.getProgress(), 1e-6);

                // Active animator2 still drives view
                animator2.setProgressImmediate(0.45);
                assertEquals(0.45, view.getProgress(), 1e-6);
            } finally {
                animator1.stop();
                animator2.stop();
            }
            return null;
        });
    }

    @Test
    void transparentStageHitTestingLeavesFramingInteriorAndRetractedSurroundTransparent() {
        var stageRef = new AtomicReference<Stage>();
        try {
            onFxThread(() -> {
                var stage = new Stage(StageStyle.TRANSPARENT);
                stageRef.set(stage);
                var view = new CompanionCreatureView(
                    CompanionMorphology.DEFAULT,
                    SurfaceMode.FILLED,
                    UnfoldQuadrant.UP_LEFT
                );
                var content = new CompanionSurfaceContent();
                view.setContentNode(content);

                var root = new Pane(view);
                root.setPickOnBounds(false);
                root.setBackground(Background.EMPTY);

                // 1. Retracted (t = 0): empty padding surround picks null, creature center picks creature
                view.setProgress(0.0);
                StageBounds retractedBounds = view.getCurrentFrame().stageBounds();
                var scene = new Scene(root, retractedBounds.stageWidth(), retractedBounds.stageHeight(), Color.TRANSPARENT);
                stage.setScene(scene);
                stage.setX(0);
                stage.setY(0);
                stage.show();
                root.applyCss();
                root.layout();

                assertFalse(view.isPickOnBounds());
                assertFalse(view.getCreatureGroup().isPickOnBounds());
                assertFalse(view.getAxesGroup().isPickOnBounds());
                assertFalse(view.getSurfaceGroup().isPickOnBounds());

                Node surroundHit = pickTopNode(root, 2.0, 2.0);
                assertNull(surroundHit, "Retracted surround padding must not intercept pointer events");

                UnfoldFrame retractedFrame = view.getCurrentFrame();
                Node creatureHit = pickTopNode(root, retractedFrame.centerX(), retractedFrame.centerY());
                assertNotNull(creatureHit, "Creature body center must be pickable");

                // 2. Unfolded FRAMING (t = 1): interior of L-frame picks null, axes & creature pick nodes
                view.setSurfaceMode(SurfaceMode.FRAMING);
                view.setProgress(1.0);
                StageBounds unfoldedBounds = view.getCurrentFrame().stageBounds();
                stage.setWidth(unfoldedBounds.stageWidth());
                stage.setHeight(unfoldedBounds.stageHeight());
                root.applyCss();
                root.layout();

                assertFalse(content.isVisible());
                assertTrue(content.isMouseTransparent());

                UnfoldFrame framingFrame = view.getCurrentFrame();
                double interiorX = (framingFrame.centerX() + framingFrame.farCornerF().getX()) * 0.5;
                double interiorY = (framingFrame.centerY() + framingFrame.farCornerF().getY()) * 0.5;
                Node framingInteriorHit = pickTopNode(root, interiorX, interiorY);
                assertNull(framingInteriorHit, "FRAMING interior must pick null (pass through to desktop)");

                // Axis midpoint is painted and pickable
                double axisMidX = (framingFrame.centerX() + framingFrame.axisEndA().getX()) * 0.5;
                double axisMidY = (framingFrame.centerY() + framingFrame.axisEndA().getY()) * 0.5;
                Node axisHit = pickTopNode(root, axisMidX, axisMidY);
                assertNotNull(axisHit, "FRAMING axis stroke must be pickable");

                // Remaining 270-degree creature body sector (away from mouth) is pickable
                double bodySampleX = framingFrame.centerX() - framingFrame.quadrant().dirX() * (framingFrame.radius() * 0.5);
                double bodySampleY = framingFrame.centerY() - framingFrame.quadrant().dirY() * (framingFrame.radius() * 0.5);
                Node bodyHit = pickTopNode(root, bodySampleX, bodySampleY);
                assertNotNull(bodyHit, "Painted creature sector must be pickable in FRAMING mode");
                return null;
            });
        } finally {
            Stage stage = stageRef.get();
            if (stage != null) {
                onFxThread(() -> {
                    stage.close();
                    return null;
                });
            }
        }
    }

    @Test
    void offscreenSnapshotsAtZeroHalfAndOneAreNonEmptyAndPixelDistinct() {
        onFxThread(() -> {
            var view = new CompanionCreatureView(
                CompanionMorphology.DEFAULT,
                SurfaceMode.FILLED,
                UnfoldQuadrant.UP_LEFT
            );
            var content = new CompanionSurfaceContent();
            content.setStatusText("Core connected");
            view.setContentNode(content);

            var root = new Pane(view);
            root.setBackground(Background.EMPTY);
            new Scene(root, 480, 420, Color.TRANSPARENT);

            WritableImage img0 = snapshotAt(view, root, 0.0);
            WritableImage imgHalf = snapshotAt(view, root, 0.5);
            WritableImage img1 = snapshotAt(view, root, 1.0);

            assertTrue(countOpaquePixels(img0) > 100, "t=0 snapshot should contain painted creature");
            assertTrue(countOpaquePixels(imgHalf) > 100, "t=0.5 snapshot should contain painted unfolding frame");
            assertTrue(countOpaquePixels(img1) > 1000, "t=1.0 snapshot should contain full unfolded surface");

            // Corner pixel (1,1) in padding stays transparent
            assertEquals(0.0, img0.getPixelReader().getColor(1, 1).getOpacity(), 1e-6);

            assertNotEquals(pixelSignature(img0), pixelSignature(imgHalf));
            assertNotEquals(pixelSignature(imgHalf), pixelSignature(img1));
            assertNotEquals(pixelSignature(img0), pixelSignature(img1));
            return null;
        });
    }

    private static WritableImage snapshotAt(CompanionCreatureView view, Pane root, double progress) {
        view.setProgress(progress);
        root.applyCss();
        root.layout();
        var params = new SnapshotParameters();
        params.setFill(Color.TRANSPARENT);
        return view.snapshot(params, null);
    }

    private static int countOpaquePixels(WritableImage image) {
        PixelReader reader = image.getPixelReader();
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        int count = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (reader.getColor(x, y).getOpacity() > 0.05) {
                    count++;
                }
            }
        }
        return count;
    }

    private static String pixelSignature(WritableImage image) {
        PixelReader reader = image.getPixelReader();
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        long hash = 1469598103934665603L;
        for (int y = 0; y < h; y += 4) {
            for (int x = 0; x < w; x += 4) {
                hash = (hash ^ reader.getArgb(x, y)) * 1099511628211L;
            }
        }
        return w + "x" + h + ":" + hash;
    }

    private static Node pickTopNode(Node node, double sceneX, double sceneY) {
        if (!node.isVisible() || node.isMouseTransparent()) {
            return null;
        }
        Point2D local = node.sceneToLocal(sceneX, sceneY);
        if (local == null) {
            return null;
        }
        if (node.getClip() != null && !node.getClip().contains(local)) {
            return null;
        }
        if (node instanceof Parent parent) {
            List<Node> children = parent.getChildrenUnmodifiable();
            for (int i = children.size() - 1; i >= 0; i--) {
                Node hit = pickTopNode(children.get(i), sceneX, sceneY);
                if (hit != null) {
                    return hit;
                }
            }
            if (node.isPickOnBounds()) {
                return node.getBoundsInLocal().contains(local) ? node : null;
            }
            if (node instanceof Region region) {
                Background bg = region.getBackground();
                if (bg != null && !bg.isEmpty() && region.contains(local)) {
                    return region;
                }
            }
            return null;
        }
        if (node.isPickOnBounds()) {
            return node.getBoundsInLocal().contains(local) ? node : null;
        }
        if (node instanceof Shape shape) {
            return shape.contains(local) ? shape : null;
        }
        return node.contains(local) ? node : null;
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
