package escoria.companion;

import escoria.companion.CompanionMorphology.PupilShape;
import escoria.companion.UnfoldGeometry.StageBounds;
import escoria.protocol.Notification;
import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Background;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

/** Independent everyday frontend for the resident Core. */
public final class Companion extends Application {
    private static final double DEFAULT_EDGE_INSET = 28.0;
    private static final double BADGE_MARGIN = 2.0;

    private final CoreNoticeGateway gateway;
    private final Path settingsPath;

    private Stage stage;
    private CompanionSettings settings = CompanionSettings.DEFAULT;
    private CompanionMorphology morphology = CompanionMorphology.DEFAULT;
    private UnfoldQuadrant quadrant = UnfoldQuadrant.UP_LEFT;
    private CompanionCreatureView view;
    private CompanionAnimator animator;
    private CompanionSurfaceContent surfaceContent;
    private final Button messageBadge = new Button();

    private Timeline pollTimeline;
    private List<Notification> latestPending = List.of();

    private double anchorScreenX;
    private double anchorScreenY;
    private boolean dragging;
    private double dragOffsetX;
    private double dragOffsetY;
    private double dragStartAnchorX;
    private double dragStartAnchorY;

    public Companion() {
        this(new CoreNoticeGateway(), CompanionSettings.defaultPath());
    }

    Companion(CoreNoticeGateway gateway, Path settingsPath) {
        this.gateway = Objects.requireNonNull(gateway, "gateway");
        this.settingsPath = Objects.requireNonNull(settingsPath, "settingsPath");
    }

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        this.stage = Objects.requireNonNull(stage, "stage");

        boolean settingsLoadFailed = false;
        try {
            settings = CompanionSettings.load(settingsPath);
        } catch (IOException ignored) {
            settings = CompanionSettings.DEFAULT;
            settingsLoadFailed = true;
        }

        stage.initStyle(StageStyle.TRANSPARENT);
        stage.setTitle("escorIA Companion");
        stage.setAlwaysOnTop(settings.alwaysOnTop());
        stage.setOpacity(settings.opacity());

        morphology = settings.applyTo(CompanionMorphology.DEFAULT);
        initializeAnchor();
        quadrant = UnfoldQuadrant.forScreenPoint(
            anchorScreenX,
            anchorScreenY,
            resolveScreenBounds(anchorScreenX, anchorScreenY)
        );

        view = new CompanionCreatureView(morphology, settings.surfaceMode(), quadrant);
        view.setAnchorScreen(anchorScreenX, anchorScreenY);
        animator = new CompanionAnimator(view);

        surfaceContent = new CompanionSurfaceContent();
        surfaceContent.applyPalette(morphology.palette());
        surfaceContent.syncFrom(settings, animator.targetExpression());
        if (settingsLoadFailed) {
            surfaceContent.setStatusText("Could not read Companion settings");
        }
        wireSurfaceCallbacks();
        view.setContentNode(surfaceContent);

        configureMessageBadge();
        wireCreatureInteractions();

        animator.progressProperty().addListener((obs, oldVal, newVal) -> {
            double p = newVal.doubleValue();
            if (p <= 1e-6 && !animator.isTargetUnfolded() && view.getSurfaceMode() != settings.surfaceMode()) {
                view.setSurfaceMode(settings.surfaceMode());
            }
            updateStageBounds();
        });

        var root = new Pane(view, messageBadge);
        root.setPickOnBounds(false);
        root.setBackground(Background.EMPTY);

        StageBounds initialBounds = UnfoldGeometry.stageBounds(
            animator.getProgress(),
            morphology,
            quadrant,
            anchorScreenX,
            anchorScreenY,
            view.getStagePadding()
        );
        var scene = new Scene(root, initialBounds.stageWidth(), initialBounds.stageHeight(), Color.TRANSPARENT);
        stage.setScene(scene);
        updateStageBounds();

        stage.setOnHidden(event -> shutdown());
        stage.show();

        pollTimeline = new Timeline(new KeyFrame(Duration.seconds(1), event -> pollCore()));
        pollTimeline.setCycleCount(Timeline.INDEFINITE);
        pollTimeline.play();
        pollCore();
    }

    private void initializeAnchor() {
        double r = morphology.radius();
        if (settings.hasAnchor()) {
            Rectangle2D vb = resolveScreenBounds(settings.anchorX(), settings.anchorY());
            anchorScreenX = clampXToBounds(settings.anchorX(), vb, r);
            anchorScreenY = clampYToBounds(settings.anchorY(), vb, r);
        } else {
            Rectangle2D vb = Screen.getPrimary().getVisualBounds();
            anchorScreenX = clampXToBounds(vb.getMaxX() - (r + DEFAULT_EDGE_INSET), vb, r);
            anchorScreenY = clampYToBounds(vb.getMaxY() - (r + DEFAULT_EDGE_INSET), vb, r);
        }
    }

    private void wireSurfaceCallbacks() {
        surfaceContent.setOnRetract(this::retractSurface);
        surfaceContent.setOnAlwaysOnTopChanged(selected -> {
            stage.setAlwaysOnTop(selected);
            settings = settings.withAlwaysOnTop(selected);
            persistSettings();
        });
        surfaceContent.setOnOpacityPreview(value -> {
            double clamped = CompanionSettings.clampOpacity(value);
            stage.setOpacity(clamped);
        });
        surfaceContent.setOnOpacityCommit(value -> {
            double clamped = CompanionSettings.clampOpacity(value);
            stage.setOpacity(clamped);
            settings = settings.withOpacity(clamped);
            persistSettings();
        });
        surfaceContent.setOnSurfaceModeSelected(this::selectSurfaceMode);
        surfaceContent.setOnPaletteSelected(this::selectPalette);
        surfaceContent.setOnPupilShapeSelected(this::selectPupilShape);
        surfaceContent.setOnExpressionSelected(this::selectExpression);
    }

    private void configureMessageBadge() {
        messageBadge.setManaged(false);
        messageBadge.setPickOnBounds(false);
        messageBadge.setVisible(false);
        messageBadge.setCursor(Cursor.HAND);
        updateBadgeStyle();
        messageBadge.setOnAction(event -> openForInteraction());
    }

    private void updateBadgeStyle() {
        CompanionPalette palette = morphology.palette();
        messageBadge.setStyle(String.format(
            Locale.ROOT,
            "-fx-background-color: %s; -fx-text-fill: %s; -fx-border-color: %s; "
                + "-fx-border-width: 1px; -fx-background-radius: 0; -fx-border-radius: 0; "
                + "-fx-font-size: 10px; -fx-font-weight: bold; -fx-padding: 2px 6px;",
            palette.accentHex(),
            CompanionPalette.MINERAL_HEX,
            palette.textHex()
        ));
    }

    private void wireCreatureInteractions() {
        Node hitNode = view.getCreatureHitNode();
        hitNode.setCursor(Cursor.HAND);
        Tooltip.install(hitNode, new Tooltip("Drag to move · Double-click to open · Right-click for options"));

        hitNode.setOnMousePressed(event -> {
            if (event.getButton() != MouseButton.PRIMARY) {
                return;
            }
            dragOffsetX = event.getScreenX() - anchorScreenX;
            dragOffsetY = event.getScreenY() - anchorScreenY;
            dragStartAnchorX = anchorScreenX;
            dragStartAnchorY = anchorScreenY;
            dragging = true;
            event.consume();
        });

        hitNode.setOnMouseDragged(event -> {
            if (!dragging || event.getButton() != MouseButton.PRIMARY) {
                return;
            }
            double nextX = event.getScreenX() - dragOffsetX;
            double nextY = event.getScreenY() - dragOffsetY;
            Rectangle2D vb = resolveScreenBounds(nextX, nextY);
            double r = morphology.radius();
            anchorScreenX = clampXToBounds(nextX, vb, r);
            anchorScreenY = clampYToBounds(nextY, vb, r);
            updateStageBounds();
            event.consume();
        });

        hitNode.setOnMouseReleased(event -> {
            if (!dragging) {
                return;
            }
            dragging = false;
            updateStageBounds();
            if (Math.hypot(anchorScreenX - dragStartAnchorX, anchorScreenY - dragStartAnchorY) > 0.5) {
                settings = settings.withAnchor(anchorScreenX, anchorScreenY);
                persistSettings();
            }
            event.consume();
        });

        hitNode.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                if (animator.isTargetUnfolded()) {
                    retractSurface();
                } else {
                    openForInteraction();
                }
                event.consume();
            }
        });

        var contextMenu = buildContextMenu();
        hitNode.setOnContextMenuRequested(event -> {
            contextMenu.show(hitNode, event.getScreenX(), event.getScreenY());
            event.consume();
        });
    }

    private ContextMenu buildContextMenu() {
        var toggleItem = new MenuItem("Open escorIA");
        toggleItem.setOnAction(event -> {
            if (animator.isTargetUnfolded()) {
                retractSurface();
            } else {
                openForInteraction();
            }
        });

        var modeGroup = new ToggleGroup();
        Map<SurfaceMode, RadioMenuItem> modeItems = new EnumMap<>(SurfaceMode.class);
        var modeMenu = new Menu("Surface Mode");
        for (SurfaceMode mode : SurfaceMode.values()) {
            var item = new RadioMenuItem(mode.displayName());
            item.setToggleGroup(modeGroup);
            item.setOnAction(event -> selectSurfaceMode(mode));
            modeItems.put(mode, item);
            modeMenu.getItems().add(item);
        }

        var expressionGroup = new ToggleGroup();
        Map<CompanionExpression, RadioMenuItem> expressionItems = new EnumMap<>(CompanionExpression.class);
        var expressionMenu = new Menu("Expression");
        for (CompanionExpression expr : CompanionExpression.values()) {
            var item = new RadioMenuItem(formatEnumName(expr));
            item.setToggleGroup(expressionGroup);
            item.setOnAction(event -> selectExpression(expr));
            expressionItems.put(expr, item);
            expressionMenu.getItems().add(item);
        }

        var closeItem = new MenuItem("Close Companion");
        closeItem.setOnAction(event -> stage.close());

        var menu = new ContextMenu(
            toggleItem,
            modeMenu,
            expressionMenu,
            new SeparatorMenuItem(),
            closeItem
        );
        menu.setOnShowing(event -> {
            toggleItem.setText(animator.isTargetUnfolded() ? "Retract" : "Open escorIA");
            RadioMenuItem activeMode = modeItems.get(settings.surfaceMode());
            if (activeMode != null) {
                activeMode.setSelected(true);
            }
            RadioMenuItem activeExpr = expressionItems.get(animator.targetExpression());
            if (activeExpr != null) {
                activeExpr.setSelected(true);
            }
        });
        return menu;
    }

    /**
     * Unfolds with a readable {@link SurfaceMode#FILLED} surface without overwriting the owner's
     * persisted {@code surfaceMode} preference.
     */
    void openForInteraction() {
        view.setSurfaceMode(SurfaceMode.FILLED);
        animator.unfold();
    }

    void retractSurface() {
        animator.retract();
        if (animator.getProgress() <= 1e-6) {
            view.setSurfaceMode(settings.surfaceMode());
        }
    }

    private void selectSurfaceMode(SurfaceMode mode) {
        if (mode == null) {
            return;
        }
        settings = settings.withSurfaceMode(mode);
        persistSettings();
        surfaceContent.syncFrom(settings, animator.targetExpression());
        view.setSurfaceMode(mode);
        if (!animator.isTargetUnfolded() && animator.getProgress() <= 0.01) {
            animator.unfold();
        }
    }

    private void selectPalette(CompanionPalette palette) {
        if (palette == null) {
            return;
        }
        settings = settings.withPalette(palette);
        morphology = settings.applyTo(morphology);
        view.setMorphology(morphology);
        surfaceContent.applyPalette(palette);
        updateBadgeStyle();
        surfaceContent.syncFrom(settings, animator.targetExpression());
        persistSettings();
    }

    private void selectPupilShape(PupilShape shape) {
        if (shape == null) {
            return;
        }
        settings = settings.withPupilShape(shape);
        morphology = settings.applyTo(morphology);
        view.setMorphology(morphology);
        surfaceContent.syncFrom(settings, animator.targetExpression());
        persistSettings();
    }

    private void selectExpression(CompanionExpression expression) {
        if (expression == null) {
            return;
        }
        animator.setExpression(expression);
        surfaceContent.syncFrom(settings, expression);
    }

    private void updateStageBounds() {
        double progress = animator.getProgress();
        if (progress <= 1e-6 && !dragging) {
            UnfoldQuadrant nextQuadrant = UnfoldQuadrant.forScreenPoint(
                anchorScreenX,
                anchorScreenY,
                resolveScreenBounds(anchorScreenX, anchorScreenY)
            );
            if (nextQuadrant != quadrant) {
                quadrant = nextQuadrant;
                view.setQuadrant(quadrant);
            }
        }

        StageBounds sb = UnfoldGeometry.stageBounds(
            progress,
            morphology,
            quadrant,
            anchorScreenX,
            anchorScreenY,
            view.getStagePadding()
        );
        view.setAnchorScreen(anchorScreenX, anchorScreenY);
        if (stage != null) {
            stage.setX(sb.stageX());
            stage.setY(sb.stageY());
            stage.setWidth(sb.stageWidth());
            stage.setHeight(sb.stageHeight());
        }
        updateBadge(sb, progress);
    }

    private void updateBadge(StageBounds sb, double progress) {
        boolean visible = !latestPending.isEmpty() && progress <= 0.01;
        messageBadge.setVisible(visible);
        if (!visible) {
            return;
        }
        int count = latestPending.size();
        messageBadge.setText(count == 1 ? "1 message" : count + " messages");
        messageBadge.applyCss();
        messageBadge.autosize();

        double badgeW = Math.max(messageBadge.getWidth(), messageBadge.prefWidth(-1));
        double badgeH = Math.max(messageBadge.getHeight(), messageBadge.prefHeight(-1));
        double maxX = Math.max(BADGE_MARGIN, sb.stageWidth() - badgeW - BADGE_MARGIN);
        double maxY = Math.max(BADGE_MARGIN, sb.stageHeight() - badgeH - BADGE_MARGIN);

        double desiredX = quadrant.dirX() < 0 ? BADGE_MARGIN : maxX;
        double desiredY = quadrant.dirY() < 0 ? BADGE_MARGIN : maxY;
        double clampedX = Math.max(BADGE_MARGIN, Math.min(maxX, desiredX));
        double clampedY = Math.max(BADGE_MARGIN, Math.min(maxY, desiredY));

        messageBadge.relocate(clampedX, clampedY);
    }

    private void pollCore() {
        gateway.submitPoll(
            pending -> Platform.runLater(() -> {
                latestPending = pending;
                surfaceContent.setStatusText("Core connected");
                surfaceContent.updateNotifications(pending, this::handleNotificationResponse);
                updateCurrentBadge();
            }),
            error -> Platform.runLater(() -> surfaceContent.setStatusText("Core unavailable"))
        );
    }

    private void handleNotificationResponse(Notification notification, String reply) {
        gateway.submitResponse(
            notification.id(),
            reply,
            () -> Platform.runLater(this::pollCore),
            error -> Platform.runLater(() -> {
                surfaceContent.markResponseFailed(notification.id());
                surfaceContent.setStatusText("Could not send reply");
            })
        );
    }

    private void updateCurrentBadge() {
        StageBounds sb = UnfoldGeometry.stageBounds(
            animator.getProgress(),
            morphology,
            quadrant,
            anchorScreenX,
            anchorScreenY,
            view.getStagePadding()
        );
        updateBadge(sb, animator.getProgress());
    }

    private void persistSettings() {
        try {
            CompanionSettings.save(settingsPath, settings);
        } catch (IOException failure) {
            surfaceContent.setStatusText("Could not save Companion settings");
        }
    }

    void shutdown() {
        if (pollTimeline != null) {
            pollTimeline.stop();
        }
        if (animator != null) {
            animator.stop();
        }
        gateway.shutdown();
    }

    static Rectangle2D resolveScreenBounds(double screenX, double screenY) {
        var exact = Screen.getScreensForRectangle(screenX, screenY, 1.0, 1.0);
        if (!exact.isEmpty()) {
            return exact.getFirst().getVisualBounds();
        }
        var nearby = Screen.getScreensForRectangle(screenX - 1.0, screenY - 1.0, 2.0, 2.0);
        if (!nearby.isEmpty()) {
            return nearby.getFirst().getVisualBounds();
        }
        return Screen.getPrimary().getVisualBounds();
    }

    private static double clampXToBounds(double x, Rectangle2D bounds, double radius) {
        double min = bounds.getMinX() + radius;
        double max = bounds.getMaxX() - radius;
        if (min > max) {
            return bounds.getMinX() + bounds.getWidth() * 0.5;
        }
        return Math.max(min, Math.min(max, x));
    }

    private static double clampYToBounds(double y, Rectangle2D bounds, double radius) {
        double min = bounds.getMinY() + radius;
        double max = bounds.getMaxY() - radius;
        if (min > max) {
            return bounds.getMinY() + bounds.getHeight() * 0.5;
        }
        return Math.max(min, Math.min(max, y));
    }

    private static String formatEnumName(Enum<?> value) {
        String lower = value.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    // Package-private inspection accessors for tests
    Stage stage() {
        return stage;
    }

    CompanionCreatureView view() {
        return view;
    }

    CompanionAnimator animator() {
        return animator;
    }

    CompanionSurfaceContent surfaceContent() {
        return surfaceContent;
    }

    Button messageBadge() {
        return messageBadge;
    }

    UnfoldQuadrant quadrant() {
        return quadrant;
    }

    CompanionSettings settings() {
        return settings;
    }

    double anchorScreenX() {
        return anchorScreenX;
    }

    double anchorScreenY() {
        return anchorScreenY;
    }
}
