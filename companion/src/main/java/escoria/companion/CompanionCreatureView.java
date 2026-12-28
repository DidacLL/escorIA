package escoria.companion;

import escoria.companion.UnfoldGeometry.SurfaceFrame;
import java.util.Objects;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Background;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Scale;
import javafx.stage.Window;

/**
 * Layered procedural JavaFX view for the geometric Companion:
 * {@code backCanvas (shadows + body + panel) -> contentNode (interactive surface) -> creatureHit -> eyeCanvas (always front)}.
 *
 * <p>JavaFX picks the creature's hit geometry and the active surface, rather than the canvas
 * rectangles. Native desktop pass-through also depends on the platform's transparent window support.
 */
public final class CompanionCreatureView extends Pane {
    private static final double TAU = 2.0 * Math.PI;

    private final Canvas backCanvas = new Canvas();
    private final Canvas eyeCanvas = new Canvas();
    private final Scale backCanvasScale = new Scale(1.0, 1.0, 0.0, 0.0);
    private final Scale eyeCanvasScale = new Scale(1.0, 1.0, 0.0, 0.0);
    private final Rectangle briefHitArea = new Rectangle();
    private final Rectangle contentClip = new Rectangle();
    private final Circle hitCircle = new Circle();
    private final Rectangle hitSquare = new Rectangle();
    private final Polygon hitPolygon = new Polygon();
    private final Affine hitPolygonTransform = new Affine();
    private int hitPolygonSides;
    private Shape activeHitNode = hitCircle;

    private CompanionMorphology morphology;
    private CompanionGesture gesture = CompanionGesture.IDLE;
    private CompanionPose pose = CompanionPose.NEUTRAL;
    private UnfoldQuadrant quadrant = UnfoldQuadrant.UP_LEFT;
    private double anchorScreenX;
    private double anchorScreenY;
    private double stagePadding = UnfoldGeometry.DEFAULT_PADDING;
    private double creatureOpacity = CompanionSettings.DEFAULT_OPACITY;
    private double panelWidthOverride = -1.0;
    private double panelHeightOverride = -1.0;
    private double envelopeWidth = -1.0;
    private double envelopeHeight = -1.0;
    private double renderScaleX = 1.0;
    private double renderScaleY = 1.0;
    private Window observedWindow;
    private String briefMessage = "";
    private Node contentNode;
    private double lastContentX = Double.NaN;
    private double lastContentY = Double.NaN;
    private double lastContentW = Double.NaN;
    private double lastContentH = Double.NaN;
    private SurfaceFrame currentFrame;
    private int renderCount;

    public CompanionCreatureView() {
        this(CompanionMorphology.DEFAULT, UnfoldQuadrant.UP_LEFT);
    }

    public CompanionCreatureView(CompanionMorphology morphology, UnfoldQuadrant quadrant) {
        this.morphology = Objects.requireNonNull(morphology, "morphology");
        this.quadrant = Objects.requireNonNull(quadrant, "quadrant");

        setPickOnBounds(false);
        setBackground(Background.EMPTY);
        setPadding(Insets.EMPTY);

        backCanvas.setManaged(false);
        backCanvas.setMouseTransparent(true);
        backCanvas.getTransforms().add(backCanvasScale);

        eyeCanvas.setManaged(false);
        eyeCanvas.setMouseTransparent(true);
        eyeCanvas.getTransforms().add(eyeCanvasScale);

        briefHitArea.setManaged(false);
        briefHitArea.setFill(Color.TRANSPARENT);
        briefHitArea.setStroke(null);
        briefHitArea.setVisible(false);
        briefHitArea.setMouseTransparent(true);

        configureHitShape(hitCircle);
        configureHitShape(hitSquare);
        configureHitShape(hitPolygon);
        hitPolygon.getTransforms().add(hitPolygonTransform);

        getChildren().addAll(backCanvas, briefHitArea, hitCircle, hitSquare, hitPolygon, eyeCanvas);
        installRenderScaleListener();
        render();
    }

    private void installRenderScaleListener() {
        ChangeListener<Number> scaleListener = (obs, oldVal, newVal) -> syncRenderScaleFromWindow();
        ChangeListener<Window> windowListener = (obs, oldWindow, newWindow) -> {
            if (observedWindow != null) {
                observedWindow.renderScaleXProperty().removeListener(scaleListener);
                observedWindow.renderScaleYProperty().removeListener(scaleListener);
            }
            observedWindow = newWindow;
            if (observedWindow != null) {
                observedWindow.renderScaleXProperty().addListener(scaleListener);
                observedWindow.renderScaleYProperty().addListener(scaleListener);
            }
            syncRenderScaleFromWindow();
        };
        sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (oldScene != null) {
                oldScene.windowProperty().removeListener(windowListener);
            }
            if (newScene != null) {
                newScene.windowProperty().addListener(windowListener);
                windowListener.changed(newScene.windowProperty(), observedWindow, newScene.getWindow());
            } else {
                windowListener.changed(null, observedWindow, null);
            }
        });
    }

    private void syncRenderScaleFromWindow() {
        if (observedWindow == null) {
            return;
        }
        setRenderScale(observedWindow.getRenderScaleX(), observedWindow.getRenderScaleY());
    }

    void setRenderScale(double scaleX, double scaleY) {
        double nextX = clampRenderScale(scaleX);
        double nextY = clampRenderScale(scaleY);
        if (Math.abs(renderScaleX - nextX) <= 1e-4 && Math.abs(renderScaleY - nextY) <= 1e-4) {
            return;
        }
        renderScaleX = nextX;
        renderScaleY = nextY;
        render();
    }

    double renderScaleX() {
        return renderScaleX;
    }

    double renderScaleY() {
        return renderScaleY;
    }

    private static double clampRenderScale(double scale) {
        if (!Double.isFinite(scale) || scale < 1.0) {
            return 1.0;
        }
        return Math.min(4.0, scale);
    }

    private static void configureHitShape(Shape shape) {
        shape.setManaged(false);
        shape.setFill(Color.TRANSPARENT);
        shape.setStroke(null);
        shape.setPickOnBounds(false);
        shape.setVisible(false);
    }

    public CompanionMorphology getMorphology() {
        return morphology;
    }

    public void setMorphology(CompanionMorphology morphology) {
        Objects.requireNonNull(morphology, "morphology");
        if (currentFrame != null && this.morphology.equals(morphology)) {
            return;
        }
        this.morphology = morphology;
        render();
    }

    /** Owner-defined opacity of the creature, independent of the unfolded information surface. */
    public void setCreatureOpacity(double opacity) {
        double next = CompanionSettings.clampOpacity(opacity);
        if (Double.compare(creatureOpacity, next) != 0) {
            creatureOpacity = next;
            render();
        }
    }

    public CompanionGesture getGesture() {
        return gesture;
    }

    public CompanionPose getPose() {
        return pose;
    }

    public UnfoldQuadrant getQuadrant() {
        return quadrant;
    }

    public void setQuadrant(UnfoldQuadrant quadrant) {
        Objects.requireNonNull(quadrant, "quadrant");
        if (currentFrame != null && this.quadrant == quadrant) {
            return;
        }
        this.quadrant = quadrant;
        render();
    }

    public void setAnchorScreen(double anchorScreenX, double anchorScreenY) {
        if (currentFrame != null
            && Math.abs(this.anchorScreenX - anchorScreenX) <= 1e-6
            && Math.abs(this.anchorScreenY - anchorScreenY) <= 1e-6) {
            return;
        }
        this.anchorScreenX = anchorScreenX;
        this.anchorScreenY = anchorScreenY;
        render();
    }

    public void setStagePadding(double stagePadding) {
        if (!Double.isFinite(stagePadding) || stagePadding < 0.0) {
            throw new IllegalArgumentException("stagePadding must be finite and >= 0");
        }
        if (currentFrame != null && Math.abs(this.stagePadding - stagePadding) <= 1e-6) {
            return;
        }
        this.stagePadding = stagePadding;
        render();
    }

    /**
     * Locks the Stage/Canvas to a fixed envelope covering up to {@code maxWidth x maxHeight}
     * in the current quadrant so unfolding and retracting never resize or reposition the Stage.
     */
    public void setFixedEnvelope(double maxWidth, double maxHeight) {
        if (Math.abs(this.envelopeWidth - maxWidth) <= 1e-6
            && Math.abs(this.envelopeHeight - maxHeight) <= 1e-6) {
            return;
        }
        this.envelopeWidth = maxWidth;
        this.envelopeHeight = maxHeight;
        render();
    }

    public void clearFixedEnvelope() {
        if (this.envelopeWidth < 0.0 && this.envelopeHeight < 0.0) {
            return;
        }
        this.envelopeWidth = -1.0;
        this.envelopeHeight = -1.0;
        render();
    }

    public void setPanelSizeOverride(double width, double height) {
        this.panelWidthOverride = width;
        this.panelHeightOverride = height;
        render();
    }

    public void clearPanelSizeOverride() {
        this.panelWidthOverride = -1.0;
        this.panelHeightOverride = -1.0;
        render();
    }

    public void setBriefMessage(String message) {
        String next = message == null ? "" : message;
        if (next.equals(this.briefMessage)) {
            return;
        }
        this.briefMessage = next;
        render();
    }

    public String getBriefMessage() {
        return briefMessage;
    }

    /** Updates the rendered gesture and evaluated pose in one pass. */
    public void setPose(CompanionGesture gesture, CompanionPose pose) {
        Objects.requireNonNull(gesture, "gesture");
        Objects.requireNonNull(pose, "pose");
        if (currentFrame != null && this.gesture == gesture && this.pose.equals(pose)) {
            return;
        }
        this.gesture = gesture;
        this.pose = pose;
        render();
    }

    public SurfaceFrame getCurrentFrame() {
        return currentFrame;
    }

    public Node getContentNode() {
        return contentNode;
    }

    public void setContentNode(Node contentNode) {
        if (this.contentNode == contentNode) {
            return;
        }
        if (this.contentNode != null) {
            getChildren().remove(this.contentNode);
        }
        this.contentNode = contentNode;
        this.lastContentX = Double.NaN;
        this.lastContentY = Double.NaN;
        this.lastContentW = Double.NaN;
        this.lastContentH = Double.NaN;
        if (contentNode != null) {
            contentNode.setManaged(false);
            // Insert between backCanvas/briefHitArea and creature hit shapes + foreground eyeCanvas.
            int insertIndex = getChildren().indexOf(hitCircle);
            getChildren().add(Math.max(1, insertIndex), contentNode);
        }
        if (currentFrame != null) {
            layoutContentNode(currentFrame);
        }
    }

    public Shape getCreatureHitCircle() {
        return hitCircle;
    }

    public Shape getCreatureHitSquare() {
        return hitSquare;
    }

    public Shape getCreatureHitPolygon() {
        return hitPolygon;
    }

    /** Returns all three hit shapes so interaction handlers bind uniformly across morphology changes. */
    public Shape[] getCreatureHitNodes() {
        return new Shape[] { hitCircle, hitSquare, hitPolygon };
    }

    public Shape getActiveCreatureHitNode() {
        return activeHitNode;
    }

    public Rectangle getBriefHitArea() {
        return briefHitArea;
    }

    public Canvas getBackCanvas() {
        return backCanvas;
    }

    public Canvas getEyeCanvas() {
        return eyeCanvas;
    }

    int renderCount() {
        return renderCount;
    }

    private void render() {
        renderCount++;
        double targetW = panelWidthOverride >= 0.0
            ? panelWidthOverride
            : UnfoldGeometry.defaultPanelWidth(gesture);
        double targetH = panelHeightOverride >= 0.0
            ? panelHeightOverride
            : UnfoldGeometry.defaultPanelHeight(gesture);

        UnfoldGeometry.StageBounds fixedBounds = (envelopeWidth >= 0.0 && envelopeHeight >= 0.0)
            ? UnfoldGeometry.envelopeBounds(
                morphology,
                quadrant,
                anchorScreenX,
                anchorScreenY,
                envelopeWidth,
                envelopeHeight,
                stagePadding
            )
            : null;

        SurfaceFrame frame = UnfoldGeometry.compute(
            morphology,
            gesture,
            pose,
            quadrant,
            anchorScreenX,
            anchorScreenY,
            targetW,
            targetH,
            stagePadding,
            fixedBounds
        );
        this.currentFrame = frame;

        double w = Math.ceil(frame.stageBounds().stageWidth());
        double h = Math.ceil(frame.stageBounds().stageHeight());
        setPrefSize(w, h);
        setMinSize(w, h);
        setMaxSize(w, h);

        double sx = renderScaleX;
        double sy = renderScaleY;
        double backingW = Math.ceil(w * sx);
        double backingH = Math.ceil(h * sy);

        if (Math.abs(backCanvas.getWidth() - backingW) > 0.5 || Math.abs(backCanvas.getHeight() - backingH) > 0.5) {
            backCanvas.setWidth(backingW);
            backCanvas.setHeight(backingH);
            eyeCanvas.setWidth(backingW);
            eyeCanvas.setHeight(backingH);
        }
        backCanvasScale.setX(1.0 / sx);
        backCanvasScale.setY(1.0 / sy);
        eyeCanvasScale.setX(1.0 / sx);
        eyeCanvasScale.setY(1.0 / sy);

        GraphicsContext backGc = backCanvas.getGraphicsContext2D();
        backGc.setTransform(1.0, 0.0, 0.0, 1.0, 0.0, 0.0);
        backGc.clearRect(0.0, 0.0, backingW, backingH);
        backGc.setTransform(sx, 0.0, 0.0, sy, 0.0, 0.0);
        CompanionRenderer.drawBackLayer(
            backGc,
            w,
            h,
            morphology,
            gesture,
            pose,
            quadrant,
            frame,
            briefMessage,
            creatureOpacity
        );

        GraphicsContext eyeGc = eyeCanvas.getGraphicsContext2D();
        eyeGc.setTransform(1.0, 0.0, 0.0, 1.0, 0.0, 0.0);
        eyeGc.clearRect(0.0, 0.0, backingW, backingH);
        eyeGc.setTransform(sx, 0.0, 0.0, sy, 0.0, 0.0);
        CompanionRenderer.drawEyeLayer(
            eyeGc,
            w,
            h,
            morphology,
            gesture,
            pose,
            frame,
            creatureOpacity
        );

        updateCreatureHitShape(frame);
        updateBriefHitArea(frame);
        layoutContentNode(frame);
    }

    private void updateCreatureHitShape(SurfaceFrame frame) {
        double r = morphology.radius();
        double cx = frame.stageBounds().centerX();
        double cy = frame.stageBounds().centerY() + pose.bob() * r;
        double hitRadius = r * Math.max(1.0, Math.max(pose.bodyX(), pose.bodyY()));

        switch (morphology.bodyShape()) {
            case CIRCLE -> {
                hitCircle.setCenterX(cx);
                hitCircle.setCenterY(cy);
                hitCircle.setRadius(hitRadius);
                activateHitShape(hitCircle);
            }
            case SQUARE -> {
                double half = hitRadius * 0.85;
                hitSquare.setX(cx - half);
                hitSquare.setY(cy - half);
                hitSquare.setWidth(half * 2.0);
                hitSquare.setHeight(half * 2.0);
                hitSquare.setRotate(Math.toDegrees(pose.roll()));
                activateHitShape(hitSquare);
            }
            case DIAMOND -> {
                positionHitPolygon(cx, cy, hitRadius, 4, -Math.PI * 0.5 + pose.roll());
                activateHitShape(hitPolygon);
            }
            case HEX -> {
                positionHitPolygon(cx, cy, hitRadius, 6, pose.roll());
                activateHitShape(hitPolygon);
            }
        }
    }

    private void updateBriefHitArea(SurfaceFrame frame) {
        boolean visible = gesture == CompanionGesture.COMMUNICATE
            && frame.briefReach() > 16.0
            && frame.briefBandHeight() > 8.0;
        briefHitArea.setVisible(visible);
        briefHitArea.setMouseTransparent(!visible);
        if (!visible) {
            return;
        }
        double cx = frame.stageBounds().centerX();
        double cy = frame.stageBounds().centerY();
        double x = quadrant.dirX() < 0 ? cx - frame.briefReach() : cx;
        double y = quadrant.dirY() < 0 ? cy - frame.briefBandHeight() : cy;
        briefHitArea.setX(x);
        briefHitArea.setY(y);
        briefHitArea.setWidth(frame.briefReach());
        briefHitArea.setHeight(frame.briefBandHeight());
    }

    private void layoutContentNode(SurfaceFrame frame) {
        if (contentNode == null) {
            return;
        }
        boolean show = gesture.isRadialPanel() && pose.info() > 0.01;
        contentNode.setVisible(show);
        contentNode.setMouseTransparent(!show);
        contentNode.setOpacity(CompanionPose.smooth(pose.info()));

        Rectangle2D cb = frame.contentBounds();
        double x = Math.round(cb.getMinX());
        double y = Math.round(cb.getMinY());
        double w = Math.max(0.0, Math.round(cb.getMaxX()) - x);
        double h = Math.max(0.0, Math.round(cb.getMaxY()) - y);

        if (contentNode.getClip() != contentClip) {
            contentNode.setClip(contentClip);
        }
        if (Double.compare(x, lastContentX) != 0
            || Double.compare(y, lastContentY) != 0
            || Double.compare(w, lastContentW) != 0
            || Double.compare(h, lastContentH) != 0) {
            lastContentX = x;
            lastContentY = y;
            lastContentW = w;
            lastContentH = h;
            contentClip.setX(0.0);
            contentClip.setY(0.0);
            contentClip.setWidth(w);
            contentClip.setHeight(h);
            if (contentNode instanceof Region region) {
                region.setManaged(false);
                region.resizeRelocate(x, y, w, h);
            } else {
                contentNode.setManaged(false);
                contentNode.relocate(x, y);
            }
        }
    }

    private void activateHitShape(Shape shape) {
        if (activeHitNode != shape) activeHitNode.setVisible(false);
        shape.setVisible(true);
        activeHitNode = shape;
    }

    private void positionHitPolygon(double cx, double cy, double radius, int sides, double angle) {
        if (hitPolygonSides != sides) {
            var points = new Double[sides * 2];
            for (int i = 0; i < sides; i++) {
                double phi = TAU * i / sides;
                points[i * 2] = Math.cos(phi);
                points[i * 2 + 1] = Math.sin(phi);
            }
            hitPolygon.getPoints().setAll(points);
            hitPolygonSides = sides;
        }
        double cosine = radius * Math.cos(angle);
        double sine = radius * Math.sin(angle);
        hitPolygonTransform.setToTransform(cosine, -sine, cx, sine, cosine, cy);
    }
}
