package escoria.companion;

import escoria.companion.CompanionMorphology.PupilShape;
import escoria.companion.UnfoldGeometry.UnfoldFrame;
import java.util.Objects;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.layout.Background;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.CubicCurveTo;
import javafx.scene.shape.Line;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/**
 * Procedural JavaFX view rendering the single-eyed geometric Companion, its radial unfolding
 * axes/surface ({@link SurfaceMode#FILLED}, {@link SurfaceMode#FRAMING}, {@link SurfaceMode#STRIP}),
 * and hosted surface content with strict transparent pass-through hit-testing.
 */
public final class CompanionCreatureView extends Pane {
    private static final double STRIP_HEIGHT = 38.0;
    private static final double AXIS_STROKE_WIDTH = 2.5;
    private static final double BORDER_STROKE_WIDTH = 1.5;

    private static final double CIRCLE_BEZIER_K = (4.0 / 3.0) * (Math.sqrt(2.0) - 1.0);

    private CompanionMorphology morphology;
    private SurfaceMode surfaceMode;
    private UnfoldQuadrant quadrant;
    private double progress;
    private double anchorScreenX;
    private double anchorScreenY;
    private double stagePadding = UnfoldGeometry.DEFAULT_PADDING;
    private UnfoldFrame currentFrame;
    private int geometryUpdateCount;
    private Node contentNode;
    private CompanionAnimator boundAnimator;
    private final ChangeListener<Number> progressListener =
        (obs, oldVal, newVal) -> setProgress(newVal.doubleValue());

    // Surface layer (FILLED polygon + far borders, or STRIP band)
    private final Group surfaceGroup = new Group();
    private final Polygon surfacePolygon = new Polygon();
    private final Path farBorderPath = new Path();
    private final Line accentStripe = new Line();

    private final Group stripGroup = new Group();
    private final Polygon stripPolygon = new Polygon();
    private final Path stripBorderPath = new Path();
    private final Line stripAccentRule = new Line();
    private final Polygon stripClipPolygon = new Polygon();

    // Radial axes & constructivist accents
    private final Group axesGroup = new Group();
    private final Line axisLineA = new Line();
    private final Line axisLineB = new Line();
    private final Polygon cornerAccentWedge = new Polygon();
    private final Circle framingStatusMarker = new Circle(4.0);

    // Creature body & fixed-origin clipped single-eye assembly
    private final Group creatureGroup = new Group();
    private final Circle bodyCircle = new Circle();
    private final Arc bodyArc = new Arc();

    private final Group eyeGroup = new Group();
    private final Circle eyeBodyClipCircle = new Circle();
    private final Arc eyeBodyClipArc = new Arc();
    private final Path scleraPath = new Path();
    private final Path pupilClipPath = new Path();

    private final Circle pupilCircle = new Circle();
    private final Polygon pupilDiamond = new Polygon();
    private final Circle pupilRing = new Circle();
    private final Rectangle pupilSlit = new Rectangle();
    private Shape activePupilNode = pupilCircle;

    public CompanionCreatureView() {
        this(CompanionMorphology.DEFAULT, SurfaceMode.FILLED, UnfoldQuadrant.UP_LEFT);
    }

    public CompanionCreatureView(
        CompanionMorphology morphology,
        SurfaceMode surfaceMode,
        UnfoldQuadrant quadrant
    ) {
        this.morphology = Objects.requireNonNull(morphology, "morphology");
        this.surfaceMode = Objects.requireNonNull(surfaceMode, "surfaceMode");
        this.quadrant = Objects.requireNonNull(quadrant, "quadrant");
        this.progress = 0.0;

        configureContainer();
        configureShapes();
        updateGeometry();
    }

    private void configureContainer() {
        setPickOnBounds(false);
        setBackground(Background.EMPTY);
        setPadding(javafx.geometry.Insets.EMPTY);

        surfaceGroup.setPickOnBounds(false);
        surfaceGroup.setManaged(false);

        stripGroup.setPickOnBounds(false);
        stripGroup.setManaged(false);
        stripGroup.setClip(stripClipPolygon);

        axesGroup.setPickOnBounds(false);
        axesGroup.setManaged(false);

        creatureGroup.setPickOnBounds(false);
        creatureGroup.setManaged(false);

        eyeGroup.setPickOnBounds(false);
        eyeGroup.setManaged(false);

        stripGroup.getChildren().addAll(stripPolygon, stripBorderPath, stripAccentRule);
        surfaceGroup.getChildren().addAll(surfacePolygon, farBorderPath, accentStripe, stripGroup);
        axesGroup.getChildren().addAll(axisLineA, axisLineB, cornerAccentWedge, framingStatusMarker);
        eyeGroup.getChildren().addAll(scleraPath, pupilCircle, pupilDiamond, pupilRing, pupilSlit);
        creatureGroup.getChildren().addAll(bodyCircle, bodyArc, eyeGroup);

        getChildren().addAll(surfaceGroup, axesGroup, creatureGroup);
    }

    private void configureShapes() {
        surfacePolygon.setStroke(null);

        farBorderPath.setFill(null);
        farBorderPath.setStrokeWidth(BORDER_STROKE_WIDTH);
        farBorderPath.setStrokeLineCap(StrokeLineCap.SQUARE);
        farBorderPath.setStrokeLineJoin(StrokeLineJoin.MITER);
        farBorderPath.setMouseTransparent(true);

        accentStripe.setStrokeWidth(3.0);
        accentStripe.setStrokeLineCap(StrokeLineCap.BUTT);
        accentStripe.setMouseTransparent(true);

        stripPolygon.setStroke(null);

        stripBorderPath.setFill(null);
        stripBorderPath.setStrokeWidth(BORDER_STROKE_WIDTH);
        stripBorderPath.setStrokeLineCap(StrokeLineCap.SQUARE);
        stripBorderPath.setMouseTransparent(true);

        stripAccentRule.setStrokeWidth(2.5);
        stripAccentRule.setStrokeLineCap(StrokeLineCap.BUTT);
        stripAccentRule.setMouseTransparent(true);

        axisLineA.setFill(null);
        axisLineA.setStrokeWidth(AXIS_STROKE_WIDTH);
        axisLineA.setStrokeLineCap(StrokeLineCap.BUTT);

        axisLineB.setFill(null);
        axisLineB.setStrokeWidth(AXIS_STROKE_WIDTH);
        axisLineB.setStrokeLineCap(StrokeLineCap.BUTT);

        cornerAccentWedge.setStroke(null);
        cornerAccentWedge.setMouseTransparent(true);

        framingStatusMarker.setStroke(null);
        framingStatusMarker.setMouseTransparent(true);

        // Unstroked circular body to prevent any radial seam artifact
        bodyCircle.setStroke(null);
        bodyArc.setType(ArcType.ROUND);
        bodyArc.setStroke(null);

        eyeBodyClipCircle.setFill(Color.BLACK);
        eyeBodyClipArc.setType(ArcType.ROUND);
        eyeBodyClipArc.setFill(Color.BLACK);

        scleraPath.setStroke(null);
        pupilClipPath.setFill(Color.BLACK);

        pupilCircle.setStroke(null);
        pupilDiamond.setStroke(null);
        pupilRing.setFill(null);
        pupilSlit.setStroke(null);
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
        updateGeometry();
    }

    public SurfaceMode getSurfaceMode() {
        return surfaceMode;
    }

    public void setSurfaceMode(SurfaceMode surfaceMode) {
        Objects.requireNonNull(surfaceMode, "surfaceMode");
        if (currentFrame != null && this.surfaceMode == surfaceMode) {
            return;
        }
        this.surfaceMode = surfaceMode;
        updateGeometry();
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
        updateGeometry();
    }

    public double getProgress() {
        return progress;
    }

    public void setProgress(double progress) {
        double clamped = UnfoldGeometry.clamp01(progress);
        if (currentFrame != null && Math.abs(this.progress - clamped) <= 1e-9) {
            return;
        }
        this.progress = clamped;
        updateGeometry();
    }

    public double getStagePadding() {
        return stagePadding;
    }

    public void setStagePadding(double stagePadding) {
        if (!Double.isFinite(stagePadding) || stagePadding < 0.0) {
            throw new IllegalArgumentException("stagePadding must be finite and >= 0, got " + stagePadding);
        }
        if (currentFrame != null && Math.abs(this.stagePadding - stagePadding) <= 1e-6) {
            return;
        }
        this.stagePadding = stagePadding;
        updateGeometry();
    }

    public void setAnchorScreen(double anchorScreenX, double anchorScreenY) {
        if (currentFrame != null
            && Math.abs(this.anchorScreenX - anchorScreenX) <= 1e-6
            && Math.abs(this.anchorScreenY - anchorScreenY) <= 1e-6) {
            return;
        }
        this.anchorScreenX = anchorScreenX;
        this.anchorScreenY = anchorScreenY;
        updateGeometry();
    }

    public UnfoldFrame getCurrentFrame() {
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
            getChildren().add(contentNode);
        }
        if (currentFrame != null) {
            updateContentNode(currentFrame);
        }
    }

    /** Binds this view to {@link CompanionAnimator} progress updates. */
    public void bind(CompanionAnimator animator) {
        Objects.requireNonNull(animator, "animator");
        if (boundAnimator != null) {
            boundAnimator.progressProperty().removeListener(progressListener);
        }
        boundAnimator = animator;
        animator.progressProperty().addListener(progressListener);
        setProgress(animator.getProgress());
    }

    int geometryUpdateCount() {
        return geometryUpdateCount;
    }

    // Inspection & interaction getters
    public Circle getBodyCircle() {
        return bodyCircle;
    }

    public Arc getBodyArc() {
        return bodyArc;
    }

    public Path getScleraPath() {
        return scleraPath;
    }

    public Node getPupilNode() {
        return activePupilNode;
    }

    public Group getAxesGroup() {
        return axesGroup;
    }

    public Polygon getSurfacePolygon() {
        return surfacePolygon;
    }

    public Polygon getStripPolygon() {
        return stripPolygon;
    }

    public Group getSurfaceGroup() {
        return surfaceGroup;
    }

    public Group getCreatureGroup() {
        return creatureGroup;
    }

    public Node getCreatureHitNode() {
        return creatureGroup;
    }

    private void updateGeometry() {
        geometryUpdateCount++;
        UnfoldFrame frame = UnfoldGeometry.compute(
            progress,
            morphology,
            quadrant,
            anchorScreenX,
            anchorScreenY,
            stagePadding
        );
        this.currentFrame = frame;

        double stageW = frame.stageBounds().stageWidth();
        double stageH = frame.stageBounds().stageHeight();
        setPrefSize(stageW, stageH);
        setMinSize(stageW, stageH);
        setMaxSize(stageW, stageH);

        updateBody(frame);
        updateEye(frame);
        updateSurfaceAndAxes(frame);
        updateContentNode(frame);
    }

    private void updateBody(UnfoldFrame frame) {
        CompanionPalette palette = morphology.palette();
        double cx = frame.centerX();
        double cy = frame.centerY();
        double r = frame.radius();

        if (frame.isClosedCircle()) {
            bodyCircle.setCenterX(cx);
            bodyCircle.setCenterY(cy);
            bodyCircle.setRadius(r);
            bodyCircle.setFill(palette.bodyColor());
            bodyCircle.setVisible(true);

            bodyArc.setVisible(false);

            eyeBodyClipCircle.setCenterX(cx);
            eyeBodyClipCircle.setCenterY(cy);
            eyeBodyClipCircle.setRadius(r);
            eyeGroup.setClip(eyeBodyClipCircle);
        } else {
            bodyCircle.setVisible(false);

            bodyArc.setCenterX(cx);
            bodyArc.setCenterY(cy);
            bodyArc.setRadiusX(r);
            bodyArc.setRadiusY(r);
            bodyArc.setStartAngle(frame.bodyStartAngleDeg());
            bodyArc.setLength(frame.bodyArcExtentDeg());
            bodyArc.setFill(palette.bodyColor());
            bodyArc.setVisible(true);

            eyeBodyClipArc.setCenterX(cx);
            eyeBodyClipArc.setCenterY(cy);
            eyeBodyClipArc.setRadiusX(r);
            eyeBodyClipArc.setRadiusY(r);
            eyeBodyClipArc.setStartAngle(frame.bodyStartAngleDeg());
            eyeBodyClipArc.setLength(frame.bodyArcExtentDeg());
            eyeGroup.setClip(eyeBodyClipArc);
        }
    }

    private void updateEye(UnfoldFrame frame) {
        CompanionPalette palette = morphology.palette();
        double cx = frame.centerX();
        double cy = frame.centerY();
        double scleraRadius = morphology.scleraRadius();

        double eyeCenterX = cx + morphology.scleraRestOffsetX() + frame.eyeShiftX();
        double eyeCenterY = cy + morphology.scleraRestOffsetY() + frame.eyeShiftY();

        applyCircularAperture(scleraPath, eyeCenterX, eyeCenterY, scleraRadius);
        scleraPath.setFill(palette.scleraColor());

        applyCircularAperture(pupilClipPath, eyeCenterX, eyeCenterY, scleraRadius);

        double pupilCenterX = cx + morphology.irisRestOffsetX() + frame.irisShiftX();
        double pupilCenterY = cy + morphology.irisRestOffsetY() + frame.irisShiftY();
        double irisRadius = Math.max(1.0, morphology.irisRadius());

        pupilCircle.setVisible(false);
        pupilCircle.setClip(null);
        pupilDiamond.setVisible(false);
        pupilDiamond.setClip(null);
        pupilRing.setVisible(false);
        pupilRing.setClip(null);
        pupilSlit.setVisible(false);
        pupilSlit.setClip(null);

        PupilShape shape = morphology.pupilShape();
        switch (shape) {
            case CIRCLE -> {
                pupilCircle.setCenterX(pupilCenterX);
                pupilCircle.setCenterY(pupilCenterY);
                pupilCircle.setRadius(irisRadius);
                pupilCircle.setFill(palette.irisColor());
                pupilCircle.setClip(pupilClipPath);
                pupilCircle.setVisible(true);
                activePupilNode = pupilCircle;
            }
            case DIAMOND -> {
                double rx = irisRadius * 1.05;
                double ry = irisRadius * 1.2;
                pupilDiamond.getPoints().setAll(
                    pupilCenterX, pupilCenterY - ry,
                    pupilCenterX + rx, pupilCenterY,
                    pupilCenterX, pupilCenterY + ry,
                    pupilCenterX - rx, pupilCenterY
                );
                pupilDiamond.setFill(palette.irisColor());
                pupilDiamond.setClip(pupilClipPath);
                pupilDiamond.setVisible(true);
                activePupilNode = pupilDiamond;
            }
            case RING -> {
                double strokeW = Math.max(2.0, irisRadius * 0.42);
                double ringR = Math.max(1.5, irisRadius - strokeW * 0.5);
                pupilRing.setCenterX(pupilCenterX);
                pupilRing.setCenterY(pupilCenterY);
                pupilRing.setRadius(ringR);
                pupilRing.setFill(null);
                pupilRing.setStroke(palette.irisColor());
                pupilRing.setStrokeWidth(strokeW);
                pupilRing.setClip(pupilClipPath);
                pupilRing.setVisible(true);
                activePupilNode = pupilRing;
            }
            case SLIT -> {
                double w = Math.max(2.0, irisRadius * 0.72);
                double h = Math.max(4.0, irisRadius * 2.1);
                pupilSlit.setX(pupilCenterX - w * 0.5);
                pupilSlit.setY(pupilCenterY - h * 0.5);
                pupilSlit.setWidth(w);
                pupilSlit.setHeight(h);
                pupilSlit.setArcWidth(w);
                pupilSlit.setArcHeight(w);
                pupilSlit.setFill(palette.irisColor());
                pupilSlit.setClip(pupilClipPath);
                pupilSlit.setVisible(true);
                activePupilNode = pupilSlit;
            }
        }
    }

    private static void applyCircularAperture(Path path, double cx, double cy, double r) {
        double k = CIRCLE_BEZIER_K * r;
        path.getElements().setAll(
            new MoveTo(cx - r, cy),
            new CubicCurveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r),
            new CubicCurveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy),
            new CubicCurveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r),
            new CubicCurveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy),
            new ClosePath()
        );
    }

    private void updateSurfaceAndAxes(UnfoldFrame frame) {
        if (frame.isClosedCircle()) {
            surfaceGroup.setVisible(false);
            axesGroup.setVisible(false);
            return;
        }

        CompanionPalette palette = morphology.palette();
        double cx = frame.centerX();
        double cy = frame.centerY();
        Point2D endA = frame.axisEndA();
        Point2D endB = frame.axisEndB();
        Point2D farF = frame.farCornerF();

        axesGroup.setVisible(true);
        axisLineA.setStartX(cx);
        axisLineA.setStartY(cy);
        axisLineA.setEndX(endA.getX());
        axisLineA.setEndY(endA.getY());
        axisLineA.setStroke(palette.bodyColor());

        axisLineB.setStartX(cx);
        axisLineB.setStartY(cy);
        axisLineB.setEndX(endB.getX());
        axisLineB.setEndY(endB.getY());
        axisLineB.setStroke(palette.bodyColor());

        // Constructivist corner accent wedge inside the opening mouth near C
        double wedgeLen = frame.radius() * 0.52 * (frame.halfAngleRad() / (Math.PI * 0.25));
        double cosA1 = Math.cos(frame.a1Rad());
        double sinA1 = Math.sin(frame.a1Rad());
        double cosA2 = Math.cos(frame.a2Rad());
        double sinA2 = Math.sin(frame.a2Rad());
        cornerAccentWedge.getPoints().setAll(
            cx, cy,
            cx + cosA1 * wedgeLen, cy + sinA1 * wedgeLen,
            cx + cosA2 * wedgeLen, cy + sinA2 * wedgeLen
        );
        cornerAccentWedge.setFill(palette.accentColor());
        cornerAccentWedge.setVisible(wedgeLen > 0.5);

        switch (surfaceMode) {
            case FILLED -> {
                surfaceGroup.setVisible(true);
                surfacePolygon.setVisible(true);
                surfacePolygon.getPoints().setAll(
                    cx, cy,
                    endA.getX(), endA.getY(),
                    farF.getX(), farF.getY(),
                    endB.getX(), endB.getY()
                );
                surfacePolygon.setFill(palette.surfaceFillColor());

                farBorderPath.getElements().setAll(
                    new MoveTo(endA.getX(), endA.getY()),
                    new LineTo(farF.getX(), farF.getY()),
                    new LineTo(endB.getX(), endB.getY())
                );
                farBorderPath.setStroke(palette.surfaceBorderColor());
                farBorderPath.setVisible(true);

                Point2D horizEnd = frame.quadrant().isHorizontalAngleFirst() ? endA : endB;
                double inset = 10.0;
                double stripeY = cy + frame.quadrant().dirY() * inset;
                double stripeX0 = cx + frame.quadrant().dirX() * (frame.radius() * 0.65);
                double stripeX1 = horizEnd.getX() - frame.quadrant().dirX() * inset;
                boolean showStripe = (frame.quadrant().dirX() > 0 ? stripeX1 > stripeX0 : stripeX1 < stripeX0)
                    && frame.contentOpacity() > 0.0;
                accentStripe.setStartX(stripeX0);
                accentStripe.setStartY(stripeY);
                accentStripe.setEndX(stripeX1);
                accentStripe.setEndY(stripeY);
                accentStripe.setStroke(palette.accentColor());
                accentStripe.setVisible(showStripe);

                stripGroup.setVisible(false);
                axisLineA.setVisible(true);
                axisLineB.setVisible(true);
                framingStatusMarker.setVisible(false);
            }
            case FRAMING -> {
                surfaceGroup.setVisible(false);
                surfacePolygon.setVisible(false);
                farBorderPath.setVisible(false);
                accentStripe.setVisible(false);
                stripGroup.setVisible(false);

                axisLineA.setVisible(true);
                axisLineB.setVisible(true);

                Point2D horizEnd = frame.quadrant().isHorizontalAngleFirst() ? endA : endB;
                double horizDx = horizEnd.getX() - cx;
                double horizDy = horizEnd.getY() - cy;
                double horizLen = Math.hypot(horizDx, horizDy);
                double markerDist = Math.min(horizLen, frame.radius() + 14.0);
                if (horizLen > 1e-3) {
                    framingStatusMarker.setCenterX(cx + (horizDx / horizLen) * markerDist);
                    framingStatusMarker.setCenterY(cy + (horizDy / horizLen) * markerDist);
                    framingStatusMarker.setFill(palette.accentColor());
                    framingStatusMarker.setVisible(true);
                } else {
                    framingStatusMarker.setVisible(false);
                }
            }
            case STRIP -> {
                surfaceGroup.setVisible(true);
                surfacePolygon.setVisible(false);
                farBorderPath.setVisible(false);
                accentStripe.setVisible(false);

                boolean horizFirst = frame.quadrant().isHorizontalAngleFirst();
                axisLineA.setVisible(horizFirst);
                axisLineB.setVisible(!horizFirst);
                framingStatusMarker.setVisible(false);

                Point2D horizEnd = horizFirst ? endA : endB;
                Point2D vertEnd = horizFirst ? endB : endA;
                double vertLen = Math.hypot(vertEnd.getX() - cx, vertEnd.getY() - cy);
                double bandH = Math.min(STRIP_HEIGHT, Math.max(0.0, vertLen));

                if (bandH <= 1.0) {
                    stripGroup.setVisible(false);
                } else {
                    stripGroup.setVisible(true);
                    double dy = frame.quadrant().dirY() * bandH;
                    double minX = Math.min(cx, horizEnd.getX());
                    double maxX = Math.max(cx, horizEnd.getX());
                    double y0 = cy;
                    double y1 = cy + dy;

                    stripPolygon.getPoints().setAll(
                        minX, y0,
                        maxX, y0,
                        maxX, y1,
                        minX, y1
                    );
                    stripPolygon.setFill(palette.surfaceFillColor());

                    double farX = horizEnd.getX();
                    stripBorderPath.getElements().setAll(
                        new MoveTo(cx, y1),
                        new LineTo(farX, y1),
                        new LineTo(farX, y0)
                    );
                    stripBorderPath.setStroke(palette.surfaceBorderColor());

                    stripAccentRule.setStartX(cx + frame.quadrant().dirX() * (frame.radius() * 0.55));
                    stripAccentRule.setStartY(y0 + frame.quadrant().dirY() * 2.0);
                    stripAccentRule.setEndX(farX);
                    stripAccentRule.setEndY(y0 + frame.quadrant().dirY() * 2.0);
                    stripAccentRule.setStroke(palette.accentColor());

                    stripClipPolygon.getPoints().setAll(
                        cx, cy,
                        endA.getX(), endA.getY(),
                        farF.getX(), farF.getY(),
                        endB.getX(), endB.getY()
                    );
                }
            }
        }
    }

    private void updateContentNode(UnfoldFrame frame) {
        if (contentNode == null) {
            return;
        }
        boolean show = surfaceMode.isFilled() && frame.contentOpacity() > 0.0;
        contentNode.setVisible(show);
        contentNode.setMouseTransparent(!show);
        contentNode.setOpacity(frame.contentOpacity());

        Rectangle2D cb = frame.contentBounds();
        if (contentNode instanceof Region region) {
            region.setManaged(false);
            region.resizeRelocate(cb.getMinX(), cb.getMinY(), cb.getWidth(), cb.getHeight());
        } else {
            contentNode.setManaged(false);
            contentNode.relocate(cb.getMinX(), cb.getMinY());
        }
    }
}
