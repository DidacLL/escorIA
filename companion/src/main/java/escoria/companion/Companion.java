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
import javafx.event.EventHandler;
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
import javafx.scene.input.ContextMenuEvent;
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
    private static final double BADGE_GAP = 4.0;
    private static final double MIN_BADGE_HEIGHT = 18.0;
    private static final double FILLED_SURFACE_HANDOFF_PROGRESS = 0.8;

    private final CoreNoticeGateway gateway;
    private final Path settingsPath;

    private Stage stage;
    private CompanionSettings settings = CompanionSettings.DEFAULT;
    private CompanionMorphology morphology = CompanionMorphology.DEFAULT;
    private UnfoldQuadrant quadrant = UnfoldQuadrant.UP_LEFT;
    private CompanionCreatureView view;
    private CompanionAnimator animator;
    private CompanionSurfaceContent surfaceContent;
    private ContextMenu contextMenu;
    private Runnable syncContextMenuState = () -> {};
    private final Button messageBadge = new Button();

    private Timeline pollTimeline;
    private List<Notification> latestPending = List.of();

    private double anchorScreenX;
    private double anchorScreenY;
    private boolean dragging;
    private boolean draggedDuringPress;
    private boolean retractedOnFirstClick;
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
        } catch (IOException | IllegalArgumentException ignored) {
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
        surfaceContent.syncFrom(settings);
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

        StageBounds initialBounds = view.getCurrentFrame().stageBounds();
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

    @Override
    public void stop() {
        shutdown();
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
        Tooltip.install(
            hitNode,
            new Tooltip("Drag to move · Click to retract framing/strip · Double-click to open · Right-click for options")
        );

        hitNode.setOnMousePressed(event -> {
            if (event.getButton() != MouseButton.PRIMARY) {
                return;
            }
            dragOffsetX = event.getScreenX() - anchorScreenX;
            dragOffsetY = event.getScreenY() - anchorScreenY;
            dragStartAnchorX = anchorScreenX;
            dragStartAnchorY = anchorScreenY;
            dragging = true;
            draggedDuringPress = false;
            if (event.getClickCount() <= 1) {
                retractedOnFirstClick = false;
            }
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
            if (Math.hypot(anchorScreenX - dragStartAnchorX, anchorScreenY - dragStartAnchorY) > 0.5) {
                draggedDuringPress = true;
            }
            updateStageBounds();
            event.consume();
        });

        hitNode.setOnMouseReleased(event -> {
            if (!dragging) {
                return;
            }
            dragging = false;
            updateStageBounds();
            if (draggedDuringPress) {
                settings = settings.withAnchor(anchorScreenX, anchorScreenY);
                persistSettings();
            }
            event.consume();
        });

        hitNode.setOnMouseClicked(event -> {
            if (event.getButton() != MouseButton.PRIMARY || draggedDuringPress) {
                return;
            }
            if (event.getClickCount() == 1) {
                if (animator.isTargetUnfolded() && !view.getSurfaceMode().isFilled()) {
                    retractedOnFirstClick = true;
                    retractSurface();
                    event.consume();
                }
            } else if (event.getClickCount() == 2) {
                if (retractedOnFirstClick) {
                    retractedOnFirstClick = false;
                    event.consume();
                    return;
                }
                if (animator.isTargetUnfolded()) {
                    retractSurface();
                } else {
                    openForInteraction();
                }
                event.consume();
            }
        });

        contextMenu = buildContextMenu();
        EventHandler<ContextMenuEvent> showMenu = event -> {
            syncContextMenuState.run();
            contextMenu.show(view, event.getScreenX(), event.getScreenY());
            event.consume();
        };
        hitNode.setOnContextMenuRequested(showMenu);
        view.getAxesGroup().setOnContextMenuRequested(showMenu);
        view.getStripPolygon().setOnContextMenuRequested(showMenu);
    }

    private ContextMenu buildContextMenu() {
        var toggleItem = new MenuItem("Unfold");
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

        var paletteGroup = new ToggleGroup();
        Map<CompanionPalette, RadioMenuItem> paletteItems = new EnumMap<>(CompanionPalette.class);
        var paletteMenu = new Menu("Palette");
        for (CompanionPalette palette : CompanionPalette.values()) {
            var item = new RadioMenuItem(formatEnumName(palette));
            item.setToggleGroup(paletteGroup);
            item.setOnAction(event -> selectPalette(palette));
            paletteItems.put(palette, item);
            paletteMenu.getItems().add(item);
        }

        var pupilGroup = new ToggleGroup();
        Map<PupilShape, RadioMenuItem> pupilItems = new EnumMap<>(PupilShape.class);
        var pupilMenu = new Menu("Pupil");
        for (PupilShape shape : PupilShape.values()) {
            var item = new RadioMenuItem(shape.displayName());
            item.setToggleGroup(pupilGroup);
            item.setOnAction(event -> selectPupilShape(shape));
            pupilItems.put(shape, item);
            pupilMenu.getItems().add(item);
        }

        var closeItem = new MenuItem("Close Companion");
        closeItem.setOnAction(event -> stage.close());

        var menu = new ContextMenu(
            toggleItem,
            modeMenu,
            paletteMenu,
            pupilMenu,
            new SeparatorMenuItem(),
            closeItem
        );
        syncContextMenuState = () -> {
            toggleItem.setText(animator.isTargetUnfolded() ? "Retract" : "Unfold");
            RadioMenuItem activeMode = modeItems.get(settings.surfaceMode());
            if (activeMode != null) {
                activeMode.setSelected(true);
            }
            RadioMenuItem activePalette = paletteItems.get(settings.palette());
            if (activePalette != null) {
                activePalette.setSelected(true);
            }
            RadioMenuItem activePupil = pupilItems.get(settings.pupilShape());
            if (activePupil != null) {
                activePupil.setSelected(true);
            }
        };
        menu.setOnShowing(event -> syncContextMenuState.run());
        syncContextMenuState.run();
        return menu;
    }

    /**
     * Unfolds with a readable {@link SurfaceMode#FILLED} surface without overwriting the owner's
     * persisted {@code surfaceMode} preference.
     */
    void openForInteraction() {
        view.setSurfaceMode(SurfaceMode.FILLED);
        animator.unfold();
        updateStageBounds();
        syncContextMenuState.run();
    }

    void retractSurface() {
        animator.retract();
        if (animator.getProgress() <= 1e-6) {
            view.setSurfaceMode(settings.surfaceMode());
        }
        updateStageBounds();
        syncContextMenuState.run();
    }

    void selectSurfaceMode(SurfaceMode mode) {
        if (mode == null) {
            return;
        }
        settings = settings.withSurfaceMode(mode);
        persistSettings();
        surfaceContent.syncFrom(settings);
        view.setSurfaceMode(mode);
        if (!animator.isTargetUnfolded() && animator.getProgress() <= 0.01) {
            animator.unfold();
        }
        updateStageBounds();
        syncContextMenuState.run();
    }

    void selectPalette(CompanionPalette palette) {
        if (palette == null) {
            return;
        }
        settings = settings.withPalette(palette);
        morphology = settings.applyTo(morphology);
        view.setMorphology(morphology);
        surfaceContent.applyPalette(palette);
        updateBadgeStyle();
        surfaceContent.syncFrom(settings);
        persistSettings();
        syncContextMenuState.run();
    }

    void selectPupilShape(PupilShape shape) {
        if (shape == null) {
            return;
        }
        settings = settings.withPupilShape(shape);
        morphology = settings.applyTo(morphology);
        view.setMorphology(morphology);
        surfaceContent.syncFrom(settings);
        persistSettings();
        syncContextMenuState.run();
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

        boolean badgeVisible = shouldShowMessageBadge(progress);
        double badgeW = 0.0;
        double badgeH = 0.0;
        if (badgeVisible) {
            int count = latestPending.size();
            String text = count == 1 ? "1 message" : count + " messages";
            if (!text.equals(messageBadge.getText())) {
                messageBadge.setText(text);
            }
            messageBadge.applyCss();
            messageBadge.autosize();
            badgeW = Math.max(messageBadge.getWidth(), messageBadge.prefWidth(-1));
            badgeH = Math.max(messageBadge.getHeight(), messageBadge.prefHeight(-1));
            double effectiveH = Math.max(MIN_BADGE_HEIGHT, badgeH);
            double requiredPadding = Math.max(
                UnfoldGeometry.DEFAULT_PADDING,
                BADGE_GAP + effectiveH + BADGE_MARGIN
            );
            view.setStagePadding(requiredPadding);
        } else {
            view.setStagePadding(UnfoldGeometry.DEFAULT_PADDING);
        }

        view.setAnchorScreen(anchorScreenX, anchorScreenY);
        StageBounds sb = view.getCurrentFrame().stageBounds();
        if (stage != null) {
            stage.setX(sb.stageX());
            stage.setY(sb.stageY());
            stage.setWidth(sb.stageWidth());
            stage.setHeight(sb.stageHeight());
        }
        positionMessageBadge(sb, badgeVisible, badgeW, badgeH, progress);
    }

    private boolean shouldShowMessageBadge(double progress) {
        return !latestPending.isEmpty()
            && !(view.getSurfaceMode().isFilled() && progress > FILLED_SURFACE_HANDOFF_PROGRESS);
    }

    private void positionMessageBadge(
        StageBounds sb,
        boolean visible,
        double badgeW,
        double badgeH,
        double progress
    ) {
        messageBadge.setVisible(visible);
        if (!visible) {
            return;
        }

        double r = morphology.radius();
        double maxX = Math.max(BADGE_MARGIN, sb.stageWidth() - badgeW - BADGE_MARGIN);
        double desiredX = sb.centerX() - badgeW * 0.5;
        double clampedX = Math.max(BADGE_MARGIN, Math.min(maxX, desiredX));

        boolean placeBelow;
        if (progress > 0.01) {
            // When unfolded in FRAMING/STRIP, keep the badge on the side opposite the open frame/strip.
            placeBelow = quadrant.dirY() < 0;
        } else {
            // When retracted, anchor below the creature (clear of the upper-left eye), flipping above
            // only if placing below would extend past the bottom of the screen's visual bounds.
            Rectangle2D vb = resolveScreenBounds(anchorScreenX, anchorScreenY);
            placeBelow = (anchorScreenY + r + BADGE_GAP + badgeH + BADGE_MARGIN) <= vb.getMaxY();
        }

        double maxY = Math.max(BADGE_MARGIN, sb.stageHeight() - badgeH - BADGE_MARGIN);
        double desiredY = placeBelow
            ? sb.centerY() + r + BADGE_GAP
            : sb.centerY() - r - BADGE_GAP - badgeH;
        double clampedY = Math.max(BADGE_MARGIN, Math.min(maxY, desiredY));

        messageBadge.relocate(clampedX, clampedY);
    }

    private void pollCore() {
        gateway.submitPoll(
            pending -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                latestPending = pending;
                surfaceContent.setStatusText("Core connected");
                surfaceContent.updateNotifications(pending, this::handleNotificationResponse);
                updateStageBounds();
            }),
            error -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                surfaceContent.setStatusText("Core unavailable");
            })
        );
    }

    private void handleNotificationResponse(Notification notification, String reply) {
        gateway.submitResponse(
            notification.id(),
            reply,
            () -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                pollCore();
            }),
            error -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                surfaceContent.markResponseFailed(notification.id());
                surfaceContent.setStatusText("Could not send reply");
            })
        );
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

    static String formatEnumName(Enum<?> value) {
        String lower = value.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    // Package-private inspection accessors for tests
    Stage stage() {
        return stage;
    }

    ContextMenu contextMenu() {
        return contextMenu;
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
