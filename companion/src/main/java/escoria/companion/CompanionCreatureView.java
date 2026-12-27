package escoria.companion;

import escoria.companion.UnfoldGeometry.SurfaceFrame;
import java.util.Objects;
import javafx.geometry.Insets;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.layout.Background;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;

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
    private final Rectangle briefHitArea = new Rectangle();
    private final Rectangle contentClip = new Rectangle();
    private final Circle hitCircle = new Circle();
    private final Rectangle hitSquare = new Rectangle();
    private final Polygon hitPolygon = new Polygon();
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
    private String briefMessage = "";
    private Node contentNode;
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

        eyeCanvas.setManaged(false);
        eyeCanvas.setMouseTransparent(true);

        briefHitArea.setManaged(false);
        briefHitArea.setFill(Color.TRANSPARENT);
        briefHitArea.setStroke(null);
        briefHitArea.setVisible(false);
        briefHitArea.setMouseTransparent(true);

        configureHitShape(hitCircle);
        configureHitShape(hitSquare);
        configureHitShape(hitPolygon);

        getChildren().addAll(backCanvas, briefHitArea, hitCircle, hitSquare, hitPolygon, eyeCanvas);
        render();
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

        if (Math.abs(backCanvas.getWidth() - w) > 0.5 || Math.abs(backCanvas.getHeight() - h) > 0.5) {
            backCanvas.setWidth(w);
            backCanvas.setHeight(h);
            eyeCanvas.setWidth(w);
            eyeCanvas.setHeight(h);
        }

        CompanionRenderer.drawBackLayer(
            backCanvas.getGraphicsContext2D(),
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
        CompanionRenderer.drawEyeLayer(
            eyeCanvas.getGraphicsContext2D(),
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

        hitCircle.setVisible(false);
        hitSquare.setVisible(false);
        hitPolygon.setVisible(false);

        switch (morphology.bodyShape()) {
            case CIRCLE -> {
                hitCircle.setCenterX(cx);
                hitCircle.setCenterY(cy);
                hitCircle.setRadius(hitRadius);
                hitCircle.setVisible(true);
                activeHitNode = hitCircle;
            }
            case SQUARE -> {
                double half = hitRadius * 0.85;
                hitSquare.setX(cx - half);
                hitSquare.setY(cy - half);
                hitSquare.setWidth(half * 2.0);
                hitSquare.setHeight(half * 2.0);
                hitSquare.setRotate(Math.toDegrees(pose.roll()));
                hitSquare.setVisible(true);
                activeHitNode = hitSquare;
            }
            case DIAMOND -> {
                setPolygonPoints(hitPolygon, cx, cy, hitRadius, 4, -Math.PI * 0.5 + pose.roll());
                hitPolygon.setVisible(true);
                activeHitNode = hitPolygon;
            }
            case HEX -> {
                setPolygonPoints(hitPolygon, cx, cy, hitRadius, 6, pose.roll());
                hitPolygon.setVisible(true);
                activeHitNode = hitPolygon;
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
        contentClip.setX(0.0);
        contentClip.setY(0.0);
        contentClip.setWidth(Math.max(0.0, cb.getWidth()));
        contentClip.setHeight(Math.max(0.0, cb.getHeight()));
        if (contentNode.getClip() != contentClip) {
            contentNode.setClip(contentClip);
        }
        if (contentNode instanceof Region region) {
            region.setManaged(false);
            region.resizeRelocate(cb.getMinX(), cb.getMinY(), cb.getWidth(), cb.getHeight());
        } else {
            contentNode.setManaged(false);
            contentNode.relocate(cb.getMinX(), cb.getMinY());
        }
    }

    private static void setPolygonPoints(
        Polygon polygon,
        double cx,
        double cy,
        double r,
        int sides,
        double angleOffset
    ) {
        Double[] pts = new Double[sides * 2];
        for (int i = 0; i < sides; i++) {
            double a = angleOffset + TAU * i / sides;
            pts[i * 2] = cx + r * Math.cos(a);
            pts[i * 2 + 1] = cy + r * Math.sin(a);
        }
        polygon.getPoints().setAll(pts);
    }
}
