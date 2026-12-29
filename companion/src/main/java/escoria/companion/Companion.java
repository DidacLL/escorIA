package escoria.companion;

import escoria.companion.CompanionSurfaceContent.Mode;
import escoria.companion.UnfoldGeometry.StageBounds;
import escoria.protocol.ApplicationPaths;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Background;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.robot.Robot;
import javafx.scene.shape.Shape;
import javafx.stage.PopupWindow;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;
import javafx.util.Duration;

/**
 * Independent everyday animated desktop creature for escorIA.
 *
 * <p>Emits configurable lifecycle, interaction, window-association and prompt events through
 * {@link CompanionCoreGateway} without duplicating Core trigger bindings, reacts expressively to
 * real Core activity and outcomes, and unfolds its own geometry for compact menu, search/prompt,
 * notifications, results, and local appearance preferences. Closing the Companion never stops Core
 * or unrelated Runs.
 */
public final class Companion extends Application {
    private static final Logger LOG = Logger.getLogger(Companion.class.getName());
    private static final double DEFAULT_EDGE_INSET = 28.0;
    private static final double ENVELOPE_PANEL_WIDTH = 340.0;
    private static final double ENVELOPE_PANEL_HEIGHT = 340.0;
    private static final double FIXED_STAGE_PADDING = 28.0;
    private static final double BADGE_MARGIN = 2.0;
    private static final double BADGE_GAP = 4.0;
    private static final double DRAG_THRESHOLD_PX = 4.0;
    private static final double WINDOW_CORNER_SNAP_PX = 56.0;
    private static final double BRIEF_AUTO_RETRACT_SECONDS = 4.2;
    private static final double PRESS_HOLD_MS = 420.0;
    private static final double DEFAULT_MULTI_CLICK_MS = 500.0;
    private static final double POLL_INTERVAL_SECONDS = 1.2;

    private static final long RESULT_RETRY_DELAY_NANOS = TimeUnit.SECONDS.toNanos(5);

    private final CompanionCoreGateway gateway;
    private final Path settingsPath;
    private final WindowDetector windowDetector = WindowDetector.platformDefault();

    private Stage stage;
    private CompanionSettings settings = CompanionSettings.DEFAULT;
    private CompanionSettings persistedSettings;
    private PauseTransition settingsSaveTimer;
    private CompanionMorphology morphology = CompanionMorphology.DEFAULT;
    private UnfoldQuadrant quadrant = UnfoldQuadrant.UP_LEFT;
    private CompanionCreatureView view;
    private CompanionAnimator animator;
    private CompanionSurfaceContent surfaceContent;
    private final Button messageBadge = new Button();
    private double badgeWidth;
    private double badgeHeight;
    private boolean badgeSizeDirty = true;
    private Rectangle2D anchorVisualBounds;
    private final javafx.collections.ListChangeListener<Screen> screensChanged = change ->
        Platform.runLater(this::reclampAnchorToActiveScreens);
    private final ExecutorService windowExecutor = Executors.newSingleThreadExecutor(action -> {
        var thread = new Thread(action, "companion-window-inspector");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean windowRefreshInFlight = new AtomicBoolean();
    private long dropGeneration;
    private double cachedMultiClickMillis = -1.0;

    private Timeline pollTimeline;
    private PauseTransition pressHoldTimer;
    private PauseTransition singleClickTimer;
    private Robot pointerRobot;
    private long lastPointerSampleNanos;

    private boolean coreConnected;
    private boolean sessionRunsActive;
    private boolean startupEventAttempted;
    private boolean shutdownDone;
    private List<Notification> latestPending = List.of();
    private List<OperationDTO> latestOperations = List.of();
    private final Set<UUID> activeEventRuns = new HashSet<>();
    private final Set<UUID> trackedOperationRuns = new LinkedHashSet<>();
    private final Set<UUID> fetchingResults = new HashSet<>();
    private final Map<UUID, Long> nextResultAttemptAt = new HashMap<>();
    private WindowAssociation associatedWindow;

    private double anchorScreenX;
    private double anchorScreenY;
    private boolean primaryPressed;
    private boolean draggedDuringPress;
    private boolean pressHoldTriggered;
    private boolean dismissedSurfaceOnFirstClick;
    private double dragOffsetX;
    private double dragOffsetY;
    private double dragStartAnchorX;
    private double dragStartAnchorY;

    public Companion() {
        this(new CompanionCoreGateway(), CompanionSettings.defaultPath());
    }

    Companion(CompanionCoreGateway gateway, Path settingsPath) {
        this.gateway = Objects.requireNonNull(gateway, "gateway");
        this.settingsPath = Objects.requireNonNull(settingsPath, "settingsPath");
    }

    public static void main(String[] args) {
        Main.main(args);
    }

    @Override
    public void start(Stage stage) {
        this.stage = Objects.requireNonNull(stage, "stage");

        boolean settingsLoadFailed = false;
        try {
            CompanionSettings.ensureTemplate(settingsPath);
            settings = CompanionSettings.load(settingsPath);
        } catch (IOException | IllegalArgumentException failure) {
            LOG.log(Level.WARNING, "Could not load Companion settings from " + settingsPath, failure);
            settings = CompanionSettings.DEFAULT;
            settingsLoadFailed = true;
        }

        persistedSettings = settings;
        settingsSaveTimer = new PauseTransition(Duration.millis(180));
        settingsSaveTimer.setOnFinished(event -> commitSettings());

        stage.initStyle(StageStyle.TRANSPARENT);
        stage.setTitle("escorIA Companion");
        stage.setAlwaysOnTop(settings.alwaysOnTop());

        morphology = settings.morphology();
        initializeAnchor();
        quadrant = UnfoldQuadrant.forScreenPoint(
            anchorScreenX,
            anchorScreenY,
            resolveScreen(anchorScreenX, anchorScreenY).getVisualBounds()
        );

        view = new CompanionCreatureView(morphology, quadrant);
        view.setCreatureOpacity(settings.opacity());
        view.setStagePadding(FIXED_STAGE_PADDING);
        view.setFixedEnvelope(ENVELOPE_PANEL_WIDTH, ENVELOPE_PANEL_HEIGHT);
        view.setAnchorScreen(anchorScreenX, anchorScreenY);

        surfaceContent = new CompanionSurfaceContent();
        surfaceContent.syncFrom(settings);
        surfaceContent.syncQuadrant(quadrant);
        if (settingsLoadFailed) {
            surfaceContent.setStatusText("Using default settings");
        }
        wireSurfaceCallbacks();
        view.setContentNode(surfaceContent);

        animator = new CompanionAnimator(view, this::updateStageBounds);
        try {
            pointerRobot = new Robot();
        } catch (RuntimeException unavailable) {
            LOG.log(Level.WARNING, "Desktop pointer tracking is unavailable", unavailable);
            pointerRobot = null;
        }
        animator.setOnBeforeStep(this::sampleDesktopPointer);

        configureMessageBadge();
        wireCreatureInteractions();

        var root = new Pane(view, messageBadge);
        root.setPickOnBounds(false);
        root.setBackground(Background.EMPTY);

        StageBounds initialBounds = view.getCurrentFrame().stageBounds();
        var scene = new Scene(root, initialBounds.stageWidth(), initialBounds.stageHeight(), Color.TRANSPARENT);
        wireSceneShortcuts(scene);
        stage.setScene(scene);
        updateStageBounds();

        stage.setOnHidden(event -> shutdown());
        stage.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (!Boolean.TRUE.equals(isFocused)) {
                handleStageFocusLost();
            }
        });
        Screen.getScreens().addListener(screensChanged);
        stage.show();
        Main.setOpenAction(() -> {
            if (stage.isIconified()) stage.setIconified(false);
            stage.toFront();
            stage.requestFocus();
        });

        animator.playOnce(CompanionGesture.WAKE, 0.9, () -> animator.setAmbientGesture(CompanionGesture.IDLE));
        animator.start();

        pollTimeline = new Timeline(new KeyFrame(Duration.seconds(POLL_INTERVAL_SECONDS), event -> pollCore()));
        pollTimeline.setCycleCount(Timeline.INDEFINITE);
        pollTimeline.play();
        pollCore();
    }

    @Override
    public void stop() {
        Main.setOpenAction(null);
        shutdown();
    }

    private void initializeAnchor() {
        double r = morphology.radius();
        if (settings.hasAnchor()) {
            Rectangle2D vb = resolveScreen(settings.anchorX(), settings.anchorY()).getVisualBounds();
            anchorScreenX = clampXToBounds(settings.anchorX(), vb, r);
            anchorScreenY = clampYToBounds(settings.anchorY(), vb, r);
        } else {
            Rectangle2D vb = Screen.getPrimary().getVisualBounds();
            anchorScreenX = clampXToBounds(vb.getMaxX() - (r + DEFAULT_EDGE_INSET), vb, r);
            anchorScreenY = clampYToBounds(vb.getMaxY() - (r + DEFAULT_EDGE_INSET), vb, r);
        }
    }

    private void wireSceneShortcuts(Scene scene) {
        var searchCombo = new KeyCodeCombination(KeyCode.SPACE, KeyCombination.CONTROL_DOWN);
        scene.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE && animator.isSurfaceTargetOpen()) {
                retractSurface();
                event.consume();
            } else if (searchCombo.match(event)) {
                openSearchSurface();
                event.consume();
            }
        });
    }

    private void wireSurfaceCallbacks() {
        surfaceContent.setOnRetract(this::retractSurface);
        surfaceContent.setOnOpenMessages(this::openPresentSurface);
        surfaceContent.setOnOpenAppearance(this::openAppearanceSurface);
        surfaceContent.setOnOpenDashboard(this::launchDashboard);
        surfaceContent.setOnCloseCompanion(() -> {
            if (stage != null) {
                stage.close();
            }
        });
        surfaceContent.setOnDetachWindow(() -> setAssociatedWindow(null, true));

        surfaceContent.setOnSearchQueryChanged(this::refreshSearchResults);
        surfaceContent.setOnSearchEntryActivated(this::activateSearchEntry);
        surfaceContent.setOnPromptSubmitted(this::submitFreeTextPrompt);
        surfaceContent.setOnFormSubmitted(this::submitOperationForm);

        surfaceContent.setOnMorphologyChanged(updated -> {
            morphology = updated;
            settings = settings.withMorphology(updated);
            view.setMorphology(updated);
            updateBadgeStyle();
            updateStageBounds();
            persistSettings();
        });
        surfaceContent.setOnAlwaysOnTopChanged(selected -> {
            if (stage != null) {
                stage.setAlwaysOnTop(selected);
            }
            settings = settings.withAlwaysOnTop(selected);
            persistSettings();
        });
        surfaceContent.setOnOpacityPreview(view::setCreatureOpacity);
        surfaceContent.setOnOpacityCommit(value -> {
            settings = settings.withOpacity(value);
            view.setCreatureOpacity(settings.opacity());
            persistSettings();
        });
    }

    private void configureMessageBadge() {
        messageBadge.setManaged(false);
        messageBadge.setPickOnBounds(false);
        messageBadge.setVisible(false);
        messageBadge.setCursor(Cursor.HAND);
        updateBadgeStyle();
        messageBadge.setOnAction(event -> openPresentSurface());
    }

    private void updateBadgeStyle() {
        badgeSizeDirty = true;
        messageBadge.setStyle(String.format(
            Locale.ROOT,
            "-fx-background-color: %s; -fx-text-fill: %s; -fx-border-color: %s; "
                + "-fx-border-width: 1px; -fx-background-radius: 0; -fx-border-radius: 0; "
                + "-fx-font-size: 10px; -fx-font-weight: bold; -fx-padding: 2px 6px;",
            morphology.pupilColorHex(),
            CompanionColors.contrastInkHex(morphology.pupilColorHex()),
            morphology.contrastInkHex()
        ));
    }

    private void wireCreatureInteractions() {
        var tooltip = new Tooltip(
            "Click / double-click / hold · Drag to move (Alt or window corner to attach) · Right-click for menu"
        );
        for (Shape hitNode : view.getCreatureHitNodes()) {
            hitNode.setCursor(Cursor.HAND);
            Tooltip.install(hitNode, tooltip);

            hitNode.setOnMouseEntered(event -> {
                if (animator != null) {
                    animator.updatePointer(
                        event.getScreenX(),
                        event.getScreenY(),
                        anchorScreenX,
                        anchorScreenY,
                        morphology.radius()
                    );
                }
            });

            hitNode.setOnMousePressed(event -> {
                if (event.getButton() == MouseButton.SECONDARY) {
                    cancelTimer(singleClickTimer);
                    cancelTimer(pressHoldTimer);
                    openMenuSurface();
                    event.consume();
                    return;
                }
                if (event.getButton() != MouseButton.PRIMARY) {
                    return;
                }
                if (event.getClickCount() > 1) {
                    cancelTimer(singleClickTimer);
                }
                dropGeneration++;
                primaryPressed = true;
                draggedDuringPress = false;
                pressHoldTriggered = false;
                dragOffsetX = event.getScreenX() - anchorScreenX;
                dragOffsetY = event.getScreenY() - anchorScreenY;
                dragStartAnchorX = anchorScreenX;
                dragStartAnchorY = anchorScreenY;

                cancelTimer(pressHoldTimer);
                pressHoldTimer = new PauseTransition(Duration.millis(PRESS_HOLD_MS));
                pressHoldTimer.setOnFinished(done -> {
                    if (primaryPressed && !draggedDuringPress) {
                        pressHoldTriggered = true;
                        cancelTimer(singleClickTimer);
                        animator.beginHold(CompanionGesture.PRESS);
                        emitInteractionEvent(CompanionEvents.PRESS_AND_HOLD, "press_and_hold");
                    }
                });
                pressHoldTimer.playFromStart();
                event.consume();
            });

            hitNode.setOnMouseDragged(event -> {
                if (!primaryPressed || event.getButton() != MouseButton.PRIMARY) {
                    return;
                }
                double prevAnchorX = anchorScreenX;
                double prevAnchorY = anchorScreenY;
                double nextX = event.getScreenX() - dragOffsetX;
                double nextY = event.getScreenY() - dragOffsetY;
                Rectangle2D vb = resolveScreen(nextX, nextY).getVisualBounds();
                double r = morphology.radius();
                anchorScreenX = clampXToBounds(nextX, vb, r);
                anchorScreenY = clampYToBounds(nextY, vb, r);

                if (!draggedDuringPress
                    && Math.hypot(anchorScreenX - dragStartAnchorX, anchorScreenY - dragStartAnchorY)
                        >= DRAG_THRESHOLD_PX) {
                    draggedDuringPress = true;
                    cancelTimer(pressHoldTimer);
                    cancelTimer(singleClickTimer);
                    animator.beginHold(CompanionGesture.DRAG);
                }
                if (draggedDuringPress) {
                    animator.updateDragDelta(anchorScreenX - prevAnchorX, anchorScreenY - prevAnchorY);
                }
                updateStageBounds();
                event.consume();
            });

            hitNode.setOnMouseReleased(event -> {
                if (!primaryPressed || event.getButton() != MouseButton.PRIMARY) {
                    return;
                }
                primaryPressed = false;
                cancelTimer(pressHoldTimer);

                if (draggedDuringPress) {
                    animator.endHold();
                    handleDropAssociation(event.getScreenX(), event.getScreenY(),
                        event.isAltDown() || event.isShiftDown());
                    settings = settings.withAnchor(anchorScreenX, anchorScreenY);
                    persistSettings();
                    updateStageBounds();
                    event.consume();
                    return;
                }
                if (pressHoldTriggered) {
                    animator.endHold();
                }
                event.consume();
            });

            hitNode.setOnMouseClicked(event -> {
                if (event.getButton() != MouseButton.PRIMARY || draggedDuringPress || pressHoldTriggered) {
                    return;
                }
                if (event.getClickCount() == 1) {
                    if (animator.isSurfaceTargetOpen()) {
                        dismissedSurfaceOnFirstClick = true;
                        retractSurface();
                        event.consume();
                        return;
                    }
                    dismissedSurfaceOnFirstClick = false;
                    animator.playOnce(CompanionGesture.CLICK, 0.75, null);
                    cancelTimer(singleClickTimer);
                    singleClickTimer = new PauseTransition(Duration.millis(multiClickIntervalMillis()));
                    singleClickTimer.setOnFinished(done ->
                        emitInteractionEvent(CompanionEvents.CLICK, "click")
                    );
                    singleClickTimer.playFromStart();
                } else if (event.getClickCount() == 2) {
                    if (dismissedSurfaceOnFirstClick) {
                        dismissedSurfaceOnFirstClick = false;
                        event.consume();
                        return;
                    }
                    cancelTimer(singleClickTimer);
                    animator.playOnce(CompanionGesture.DOUBLE_CLICK, 0.9, null);
                    emitInteractionEvent(CompanionEvents.DOUBLE_CLICK, "double_click");
                }
                event.consume();
            });
        }

        view.getBriefHitArea().setCursor(Cursor.HAND);
        view.getBriefHitArea().setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                if (surfaceContent.hasRunResult() || !latestPending.isEmpty()) {
                    openPresentSurface();
                } else {
                    retractSurface();
                }
                event.consume();
            }
        });
    }

    private void handleDropAssociation(double pointerX, double pointerY, boolean explicitAttachModifier) {
        if (shutdownDone) return;
        long generation = ++dropGeneration;
        Optional<WindowDetector.NativePoint> capturedCursor = windowDetector.cursorPosition();
        Screen cursorScreen = resolveScreen(pointerX, pointerY);
        WindowDetector.ScreenGeometry cursorGeom = toScreenGeometry(cursorScreen);
        List<WindowDetector.ScreenGeometry> allScreens = Screen.getScreens().stream()
            .map(Companion::toScreenGeometry)
            .toList();
        double radius = morphology.radius();
        long selfPid = ProcessHandle.current().pid();
        try {
            windowExecutor.execute(() -> {
                var targetOpt = capturedCursor.isPresent()
                    ? windowDetector.windowAt(capturedCursor.get().x(), capturedCursor.get().y(), selfPid)
                    : windowDetector.windowAtCursor(selfPid);
                if (targetOpt.isEmpty()) {
                    Platform.runLater(() -> {
                        if (shutdownDone || generation != dropGeneration) return;
                        refreshQuadrantForCurrentAnchor();
                        if (associatedWindow != null) {
                            setAssociatedWindow(null, true);
                        }
                    });
                    return;
                }
                WindowAssociation.CursorTarget drop = targetOpt.get();
                WindowAssociation target = drop.window();
                double threshold = windowDetector.snapThresholdNative(WINDOW_CORNER_SNAP_PX, cursorGeom);
                boolean snap = explicitAttachModifier || target.isNearCorner(drop.x(), drop.y(), threshold);
                WindowDetector.LogicalPoint snapped = null;
                if (snap) {
                    double[] corner = target.nearestCorner(drop.x(), drop.y());
                    snapped = windowDetector.resolveCornerPoint(
                        drop,
                        (int) Math.round(corner[0]),
                        (int) Math.round(corner[1]),
                        pointerX,
                        pointerY,
                        cursorGeom,
                        allScreens
                    );
                }
                WindowDetector.LogicalPoint finalSnapped = snapped;
                Platform.runLater(() -> {
                    if (shutdownDone || generation != dropGeneration) return;
                    if (finalSnapped != null) {
                        var vb = new Rectangle2D(
                            finalSnapped.screen().visualMinX(), finalSnapped.screen().visualMinY(),
                            finalSnapped.screen().visualWidth(), finalSnapped.screen().visualHeight()
                        );
                        anchorScreenX = clampXToBounds(finalSnapped.x(), vb, radius);
                        anchorScreenY = clampYToBounds(finalSnapped.y(), vb, radius);
                        anchorVisualBounds = null;
                        refreshQuadrantForCurrentAnchor();
                        setAssociatedWindow(target, true);
                        settings = settings.withAnchor(anchorScreenX, anchorScreenY);
                        persistSettings();
                        updateStageBounds();
                    } else {
                        refreshQuadrantForCurrentAnchor();
                        if (associatedWindow != null && associatedWindow.windowHandle() != target.windowHandle()) {
                            setAssociatedWindow(null, true);
                        }
                    }
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Companion shutting down.
        }
    }

    static WindowDetector.ScreenGeometry toScreenGeometry(Screen screen) {
        Rectangle2D b = screen.getBounds();
        Rectangle2D vb = screen.getVisualBounds();
        return new WindowDetector.ScreenGeometry(
            b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight(),
            vb.getMinX(), vb.getMinY(), vb.getWidth(), vb.getHeight(),
            screen.getOutputScaleX(), screen.getOutputScaleY()
        );
    }

    private void refreshQuadrantForCurrentAnchor() {
        if (view == null || surfaceContent == null) return;
        UnfoldQuadrant next = UnfoldQuadrant.forScreenPoint(anchorScreenX, anchorScreenY, anchorVisualBounds());
        if (next != quadrant) {
            quadrant = next;
            view.setQuadrant(quadrant);
            surfaceContent.syncQuadrant(quadrant);
        }
    }

    private void reclampAnchorToActiveScreens() {
        anchorVisualBounds = null;
        if (shutdownDone || stage == null) return;
        Rectangle2D vb = resolveScreen(anchorScreenX, anchorScreenY).getVisualBounds();
        double r = morphology.radius();
        double clampedX = clampXToBounds(anchorScreenX, vb, r);
        double clampedY = clampYToBounds(anchorScreenY, vb, r);
        if (Math.abs(clampedX - anchorScreenX) > 0.5 || Math.abs(clampedY - anchorScreenY) > 0.5) {
            anchorScreenX = clampedX;
            anchorScreenY = clampedY;
            settings = settings.withAnchor(anchorScreenX, anchorScreenY);
            persistSettings();
        }
        updateStageBounds();
    }

    private void refreshAssociatedWindowAsync() {
        WindowAssociation previous = associatedWindow;
        if (previous == null || shutdownDone || !windowRefreshInFlight.compareAndSet(false, true)) return;
        try {
            windowExecutor.execute(() -> {
                try {
                    var latest = windowDetector.refresh(previous);
                    Platform.runLater(() -> {
                        if (shutdownDone || associatedWindow == null
                            || associatedWindow.windowHandle() != previous.windowHandle()
                            || associatedWindow.processId() != previous.processId()) {
                            return;
                        }
                        if (latest.isPresent()) {
                            associatedWindow = latest.get();
                            refreshMenuContext();
                        } else {
                            setAssociatedWindow(null, true);
                        }
                    });
                } finally {
                    windowRefreshInFlight.set(false);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException rejected) {
            windowRefreshInFlight.set(false);
        }
    }

    void setAssociatedWindow(WindowAssociation window, boolean emitEvent) {
        boolean changed = !Objects.equals(associatedWindow, window);
        this.associatedWindow = window;
        updateAmbientFromState(hasActiveSessionRuns());
        refreshMenuContext();
        if (emitEvent && changed) {
            emitInteractionEvent(
                CompanionEvents.WINDOW_ASSOCIATED,
                window == null ? "window_detached" : "window_associated"
            );
            if (window != null) {
                showBriefMessage("Attached: " + window.shortLabel());
            }
        }
    }

    void openMenuSurface() {
        view.clearPanelSizeOverride();
        refreshMenuContext();
        surfaceContent.syncQuadrant(quadrant);
        surfaceContent.setMode(Mode.MENU);
        refreshSearchResults("");
        animator.openSurface(CompanionGesture.MENU);
        updateStageBounds();
        focusStageForOpenSurface();
        Platform.runLater(() -> surfaceContent.focusSearchField(true));
        gateway.submitRefreshCatalog(
            ops -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                latestOperations = ops;
                if (surfaceContent.getMode() == Mode.MENU || surfaceContent.getMode() == Mode.SEARCH) {
                    refreshMenuContext();
                    refreshSearchResults(surfaceContent.getSearchQuery());
                }
            }),
            error -> Platform.runLater(() -> {
                if (!gateway.isShutdown()) {
                    LOG.log(Level.WARNING, "Could not refresh the Operation catalog", error);
                    surfaceContent.setStatusText("Could not refresh Operations");
                }
            })
        );
    }

    void openSearchSurface() {
        openMenuSurface();
    }

    void openPresentSurface() {
        view.clearPanelSizeOverride();
        surfaceContent.syncQuadrant(quadrant);
        surfaceContent.setMode(Mode.PRESENT);
        animator.openSurface(CompanionGesture.PRESENT);
        updateStageBounds();
        focusStageForOpenSurface();
    }

    void openAppearanceSurface() {
        refreshAppearanceSettings();
        view.setPanelSizeOverride(340.0, 340.0);
        surfaceContent.syncQuadrant(quadrant);
        surfaceContent.syncFrom(settings);
        surfaceContent.setMode(Mode.APPEARANCE);
        animator.openSurface(CompanionGesture.PRESENT);
        updateStageBounds();
        focusStageForOpenSurface();
    }

    private void refreshAppearanceSettings() {
        cancelTimer(settingsSaveTimer);
        commitSettings();
        if (!Objects.equals(settings, persistedSettings)) return;
        try {
            CompanionSettings latest = CompanionSettings.load(settingsPath);
            if (latest.equals(settings)) return;
            settings = latest;
            persistedSettings = latest;
            morphology = latest.morphology();
            if (stage != null) stage.setAlwaysOnTop(latest.alwaysOnTop());
            view.setCreatureOpacity(latest.opacity());
            view.setMorphology(morphology);
            if (latest.anchorX() != null && latest.anchorY() != null) {
                anchorScreenX = latest.anchorX();
                anchorScreenY = latest.anchorY();
            }
            reclampAnchorToActiveScreens();
            updateBadgeStyle();
        } catch (IOException | IllegalArgumentException failure) {
            surfaceContent.setStatusText("Could not load settings");
        }
    }

    private void focusStageForOpenSurface() {
        if (stage != null) {
            stage.requestFocus();
        }
    }

    /**
     * Retracts any open interactive surface when the owner clicks outside the Companion/box,
     * while preserving open surfaces while a child popup (e.g. ComboBox/ColorPicker) is active.
     */
    void handleStageFocusLost() {
        if (animator == null || !animator.isSurfaceTargetOpen()) {
            return;
        }
        CompanionGesture active = animator.getActiveSurface();
        if (active == null || !active.isRadialPanel()) {
            return;
        }
        if (hasShowingOwnedWindow()) {
            return;
        }
        retractSurface();
    }

    private boolean hasShowingOwnedWindow() {
        if (stage == null) {
            return false;
        }
        for (Window window : Window.getWindows()) {
            if (!window.isShowing() || window == stage) {
                continue;
            }
            if (window instanceof PopupWindow popup && popup.getOwnerWindow() == stage) {
                return true;
            }
            if (window instanceof Stage child && child.getOwner() == stage) {
                return true;
            }
        }
        return false;
    }

    void showBriefMessage(String message) {
        if (message == null || message.isBlank()) {
            return;
        }
        view.setBriefMessage(message);
        if (!animator.isSurfaceTargetOpen() || animator.getActiveSurface() == CompanionGesture.COMMUNICATE) {
            refreshQuadrantForCurrentAnchor();
            view.clearPanelSizeOverride();
            animator.openSurface(CompanionGesture.COMMUNICATE, BRIEF_AUTO_RETRACT_SECONDS);
            updateStageBounds();
        }
    }

    void retractSurface() {
        view.clearPanelSizeOverride();
        animator.retractSurface();
        updateStageBounds();
    }

    private void refreshMenuContext() {
        surfaceContent.updateMenuContext(associatedWindow, latestPending.size());
    }

    private List<CompanionSearchIndex.Entry> buildMenuSearchEntries() {
        var entries = new ArrayList<CompanionSearchIndex.Entry>();
        entries.add(new CompanionSearchIndex.Entry(
            CompanionSearchIndex.EntryKind.MENU_ACTION,
            "action.dashboard",
            "Open Dashboard",
            "Control panel, triggers & Routine authoring",
            "dashboard settings triggers routines control panel",
            null
        ));
        entries.add(new CompanionSearchIndex.Entry(
            CompanionSearchIndex.EntryKind.MENU_ACTION,
            "action.messages",
            "Messages & Notifications",
            latestPending.isEmpty() ? "View pending messages" : latestPending.size() + " pending",
            "messages notifications replies questions",
            null
        ));
        entries.add(new CompanionSearchIndex.Entry(
            CompanionSearchIndex.EntryKind.MENU_ACTION,
            "action.appearance",
            "Appearance & Morphology",
            "Body, eye, pupil shapes, colours & shadows",
            "appearance morphology shapes colors shadows opacity always on top",
            null
        ));
        if (associatedWindow != null) {
            entries.add(new CompanionSearchIndex.Entry(
                CompanionSearchIndex.EntryKind.MENU_ACTION,
                "action.detach",
                "Detach Window",
                "Currently attached to " + associatedWindow.shortLabel(),
                "detach window unattach release",
                null
            ));
        }
        return entries;
    }

    private void refreshSearchResults(String query) {
        List<CompanionSearchIndex.Entry> ranked = CompanionSearchIndex.rank(
            query,
            buildMenuSearchEntries(),
            latestOperations,
            8
        );
        surfaceContent.updateSearchResults(query, ranked);
    }

    private void activateSearchEntry(CompanionSearchIndex.Entry entry) {
        if (entry == null) {
            return;
        }
        switch (entry.kind()) {
            case MENU_ACTION -> {
                switch (entry.id()) {
                    case "action.dashboard" -> {
                        retractSurface();
                        launchDashboard();
                    }
                    case "action.messages" -> openPresentSurface();
                    case "action.appearance" -> openAppearanceSurface();
                    case "action.detach" -> {
                        setAssociatedWindow(null, true);
                        retractSurface();
                    }
                    default -> retractSurface();
                }
            }
            case OPERATION -> {
                if (entry.operation() != null) {
                    invokeOperationFromSearch(entry.operation());
                }
            }
        }
    }

    private void invokeOperationFromSearch(OperationDTO op) {
        var inputType = op.inputType();
        if (inputType != null && Void.class.getName().equals(inputType.name())) {
            retractSurface();
            runTrackedOperation(op, null);
            return;
        }
        if (inputType != null && String.class.getName().equals(inputType.name())) {
            surfaceContent.showOperationInputForm(op, "Text input", "");
            return;
        }
        if (inputType != null && inputType.fields() != null && inputType.fields().size() == 1
            && String.class.getName().equals(inputType.fields().getFirst().type().name())) {
            String fieldName = inputType.fields().getFirst().name();
            surfaceContent.showOperationInputForm(op, fieldName, "");
            return;
        }
        // Complex input contract: open Dashboard or inform clearly without turning Companion into Playground.
        retractSurface();
        launchDashboard();
        animator.playOnce(CompanionGesture.ATTENTION, 1.4, null);
    }

    private void submitOperationForm(OperationDTO op, String value) {
        Object inputPayload = value;
        var inputType = op.inputType();
        if (inputType != null && inputType.fields() != null && inputType.fields().size() == 1) {
            var map = new LinkedHashMap<String, Object>();
            map.put(inputType.fields().getFirst().name(), value);
            inputPayload = map;
        }
        retractSurface();
        runTrackedOperation(op, inputPayload);
    }

    private void runTrackedOperation(OperationDTO op, Object input) {
        String label = op.title() != null && !op.title().isBlank() ? op.title() : op.className();
        animator.setAmbientGesture(CompanionGesture.ACTIVITY);
        gateway.submitRunOperation(
            op.className(),
            input,
            runId -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                trackedOperationRuns.add(runId);
                pollCore();
            }),
            error -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                animator.playOnce(CompanionGesture.FAILURE, 1.6, null);
                showBriefMessage("Could not start " + label);
            })
        );
    }

    private void submitFreeTextPrompt(String text) {
        retractSurface();
        var payload = CompanionEvents.PromptPayload.of(text, associatedWindow);
        gateway.submitEmitEvent(
            CompanionEvents.PROMPT,
            payload,
            runIds -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                if (runIds.isEmpty()) {
                    animator.playOnce(CompanionGesture.CURIOUS, 1.8, null);
                    showBriefMessage("No prompt Run started");
                } else {
                    activeEventRuns.addAll(runIds);
                    animator.setAmbientGesture(CompanionGesture.ACTIVITY);
                    pollCore();
                }
            }),
            error -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                animator.playOnce(CompanionGesture.DISCONNECT, 1.6, null);
                showBriefMessage("Could not confirm prompt");
            })
        );
    }

    private void emitInteractionEvent(String eventName, String interaction) {
        var payload = CompanionEvents.InteractionPayload.of(interaction, associatedWindow);
        gateway.submitEmitEvent(
            eventName,
            payload,
            runIds -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                if (!runIds.isEmpty()) {
                    activeEventRuns.addAll(runIds);
                    animator.setAmbientGesture(CompanionGesture.ACTIVITY);
                    pollCore();
                }
            }),
            error -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                if (CompanionEvents.STARTUP.equals(eventName)) {
                    if (error instanceof CompanionCoreGateway.EventConnectionException) {
                        // No event was sent. The next observed Core connection can safely retry.
                        startupEventAttempted = false;
                    } else {
                        // A request may already have reached Core; retrying could repeat its effects.
                        showBriefMessage("Could not confirm startup event");
                    }
                } else {
                    showBriefMessage("Could not confirm interaction");
                }
            })
        );
    }

    private void pollCore() {
        gateway.submitPoll(
            snapshot -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                boolean reconnected = !coreConnected;
                coreConnected = true;
                if (reconnected) {
                    nextResultAttemptAt.clear();
                }
                latestPending = snapshot.notifications();
                boolean operationsChanged = !latestOperations.equals(snapshot.operations());
                latestOperations = snapshot.operations();
                if (operationsChanged && (surfaceContent.getMode() == Mode.MENU
                    || surfaceContent.getMode() == Mode.SEARCH)) {
                    refreshSearchResults(surfaceContent.getSearchQuery());
                }

                if (!startupEventAttempted) {
                    startupEventAttempted = true;
                    emitInteractionEvent(CompanionEvents.STARTUP, "startup");
                } else if (reconnected) {
                    animator.playOnce(CompanionGesture.ATTENTION, 1.2, null);
                }

                surfaceContent.setStatusText("Core connected");
                surfaceContent.updateNotifications(latestPending, this::handleNotificationResponse);
                refreshAssociatedWindowAsync();
                refreshMenuContext();

                observeActiveRuns(snapshot.activeRuns());
                updateStageBounds();
            }),
            error -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                coreConnected = false;
                sessionRunsActive = false;
                latestOperations = List.of();
                if (surfaceContent.getMode() == Mode.MENU || surfaceContent.getMode() == Mode.SEARCH) {
                    refreshSearchResults(surfaceContent.getSearchQuery());
                }
                surfaceContent.setStatusText("Core unavailable");
                animator.setAmbientGesture(CompanionGesture.DISCONNECT);
            })
        );
    }

    private void observeActiveRuns(List<RunSummary> activeRuns) {
        var activeIds = new HashSet<UUID>();
        for (RunSummary summary : activeRuns) {
            activeIds.add(summary.id());
        }
        activeEventRuns.retainAll(activeIds);
        boolean anyTrackedRunning = !activeEventRuns.isEmpty();
        long now = System.nanoTime();
        for (UUID id : trackedOperationRuns) {
            if (activeIds.contains(id)) {
                anyTrackedRunning = true;
                nextResultAttemptAt.remove(id);
            } else if (coreConnected
                && fetchingResults.isEmpty()
                && now - nextResultAttemptAt.getOrDefault(id, now) >= 0
                && fetchingResults.add(id)) {
                fetchCompletedTrackedRun(id);
            }
        }
        sessionRunsActive = anyTrackedRunning;
        updateAmbientFromState(anyTrackedRunning);
    }

    private boolean hasActiveSessionRuns() {
        return sessionRunsActive;
    }

    private void updateAmbientFromState(boolean anyRunning) {
        if (!coreConnected) {
            animator.setAmbientGesture(CompanionGesture.DISCONNECT);
        } else if (anyRunning) {
            animator.setAmbientGesture(CompanionGesture.ACTIVITY);
        } else if (associatedWindow != null) {
            animator.setAmbientGesture(CompanionGesture.CORNER);
        } else {
            animator.setAmbientGesture(CompanionGesture.IDLE);
        }
    }

    private void fetchCompletedTrackedRun(UUID id) {
        boolean submitted = gateway.submitFetchRun(
            id,
            dto -> Platform.runLater(() -> {
                fetchingResults.remove(id);
                if (gateway.isShutdown() || shutdownDone || !trackedOperationRuns.contains(id)) {
                    return;
                }
                if (dto == null) {
                    retireTrackedRun(id);
                    showBriefMessage("Run no longer available");
                } else if (dto.finishedAt() != null) {
                    retireTrackedRun(id);
                    presentRunOutcome(dto);
                } else {
                    nextResultAttemptAt.put(id, System.nanoTime() + RESULT_RETRY_DELAY_NANOS);
                }
            }),
            error -> Platform.runLater(() -> {
                fetchingResults.remove(id);
                if (gateway.isShutdown() || shutdownDone || !trackedOperationRuns.contains(id)) {
                    return;
                }
                boolean firstFailure = !nextResultAttemptAt.containsKey(id);
                nextResultAttemptAt.put(id, System.nanoTime() + RESULT_RETRY_DELAY_NANOS);
                if (firstFailure) {
                    LOG.log(Level.WARNING, "Could not fetch Run " + id, error);
                    showBriefMessage("Could not retrieve Run result");
                }
            })
        );
        if (!submitted) {
            fetchingResults.remove(id);
        }
    }

    private void retireTrackedRun(UUID id) {
        trackedOperationRuns.remove(id);
        nextResultAttemptAt.remove(id);
    }

    private void presentRunOutcome(RunDTO dto) {
        String title = simpleName(dto.operationClass());
        if (dto.exception() != null && !dto.exception().isBlank()) {
            animator.playOnce(CompanionGesture.FAILURE, 1.8, null);
            surfaceContent.showRunResult(title + " failed", dto.exception());
            showBriefMessage(title + " failed");
            return;
        }
        // Completion reports the Run's execution status. The result's meaning belongs to the Operation.
        animator.playOnce(CompanionGesture.ATTENTION, 1.6, null);
        String outputText = dto.output() == null || dto.output().isNull()
            ? "Completed"
            : (dto.output().isString() ? dto.output().asString() : dto.output().toString());
        surfaceContent.showRunResult(title, outputText);
        String brief = outputText.replace('\n', ' ').strip();
        if (brief.length() > 36) {
            brief = brief.substring(0, 35) + "\u2026";
        }
        showBriefMessage(brief.isEmpty() ? "Completed" : brief);
    }

    private void handleNotificationResponse(Notification notification, String reply) {
        gateway.submitResponse(
            notification.id(),
            reply,
            () -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                animator.playOnce(CompanionGesture.AFFIRM, 1.2, null);
                pollCore();
            }),
            error -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                surfaceContent.markResponseFailed(notification.id());
                surfaceContent.setStatusText("Could not send reply");
                animator.playOnce(CompanionGesture.FAILURE, 1.5, null);
            })
        );
    }

    private void launchDashboard() {
        Path launcher = resolveDashboardLauncher();
        if (launcher != null) {
            try {
                Path root = ApplicationPaths.ROOT.toAbsolutePath().normalize();
                var builder = new ProcessBuilder(launcher.toString())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD);
                builder.environment().put("ESCORIA_ROOT", root.toString());
                if (Files.isDirectory(root)) {
                    builder.directory(root.toFile());
                }
                builder.start();
                showBriefMessage("Opening Dashboard…");
                return;
            } catch (IOException failure) {
                LOG.log(Level.WARNING, "Could not launch Dashboard at " + launcher, failure);
            }
        }
        showBriefMessage("Start Dashboard separately");
    }

    private static Path resolveDashboardLauncher() {
        Path appDir = ApplicationPaths.launcherDirectory();
        Path application = ApplicationPaths.findExecutable(appDir, ApplicationPaths.APPLICATION_LAUNCHER);
        if (application != null) {
            return application;
        }
        return ApplicationPaths.findExecutable(appDir, ApplicationPaths.DASHBOARD_LAUNCHER);
    }

    private void updateStageBounds() {
        if (view == null || animator == null) {
            return;
        }
        if (animator.isSurfaceRetracted() && !primaryPressed) {
            UnfoldQuadrant nextQuadrant = UnfoldQuadrant.forScreenPoint(
                anchorScreenX,
                anchorScreenY,
                anchorVisualBounds()
            );
            if (nextQuadrant != quadrant) {
                quadrant = nextQuadrant;
                view.setQuadrant(quadrant);
                surfaceContent.syncQuadrant(quadrant);
            }
        }

        boolean badgeVisible = shouldShowMessageBadge();
        double badgeW = 0.0;
        double badgeH = 0.0;
        if (badgeVisible) {
            int count = latestPending.size();
            String text = count == 1 ? "1 message" : count + " messages";
            if (!text.equals(messageBadge.getText())) {
                messageBadge.setText(text);
                badgeSizeDirty = true;
            }
            if (badgeSizeDirty) {
                messageBadge.applyCss();
                messageBadge.autosize();
                badgeWidth = Math.max(messageBadge.getWidth(), messageBadge.prefWidth(-1));
                badgeHeight = Math.max(messageBadge.getHeight(), messageBadge.prefHeight(-1));
                badgeSizeDirty = false;
            }
            badgeW = badgeWidth;
            badgeH = badgeHeight;
        }

        view.setAnchorScreen(anchorScreenX, anchorScreenY);
        StageBounds sb = view.getCurrentFrame().stageBounds();
        if (stage != null) {
            if (!Double.isFinite(stage.getX()) || Math.abs(stage.getX() - sb.stageX()) > 0.25) {
                stage.setX(sb.stageX());
            }
            if (!Double.isFinite(stage.getY()) || Math.abs(stage.getY() - sb.stageY()) > 0.25) {
                stage.setY(sb.stageY());
            }
            if (!Double.isFinite(stage.getWidth()) || Math.abs(stage.getWidth() - sb.stageWidth()) > 0.25) {
                stage.setWidth(sb.stageWidth());
            }
            if (!Double.isFinite(stage.getHeight()) || Math.abs(stage.getHeight() - sb.stageHeight()) > 0.25) {
                stage.setHeight(sb.stageHeight());
            }
        }
        positionMessageBadge(sb, badgeVisible, badgeW, badgeH);
    }

    private boolean shouldShowMessageBadge() {
        return !latestPending.isEmpty()
            && !(animator.isSurfaceTargetOpen()
                && surfaceContent.getMode() == Mode.PRESENT
                && animator.getSurfaceProgress() > 0.75);
    }

    private void positionMessageBadge(StageBounds sb, boolean visible, double badgeW, double badgeH) {
        messageBadge.setVisible(visible);
        if (!visible) {
            return;
        }
        double r = morphology.radius();
        double maxX = Math.max(BADGE_MARGIN, sb.stageWidth() - badgeW - BADGE_MARGIN);
        double clampedX = Math.max(BADGE_MARGIN, Math.min(maxX, sb.centerX() - badgeW * 0.5));

        Rectangle2D vb = anchorVisualBounds();
        boolean placeBelow = (anchorScreenY + r + BADGE_GAP + badgeH + BADGE_MARGIN) <= vb.getMaxY();
        double maxY = Math.max(BADGE_MARGIN, sb.stageHeight() - badgeH - BADGE_MARGIN);
        double desiredY = placeBelow
            ? sb.centerY() + r + BADGE_GAP
            : sb.centerY() - r - BADGE_GAP - badgeH;
        double clampedY = Math.max(BADGE_MARGIN, Math.min(maxY, desiredY));
        messageBadge.relocate(clampedX, clampedY);
    }

    private Rectangle2D anchorVisualBounds() {
        if (anchorVisualBounds == null || !anchorVisualBounds.contains(anchorScreenX, anchorScreenY)) {
            anchorVisualBounds = resolveScreen(anchorScreenX, anchorScreenY).getVisualBounds();
        }
        return anchorVisualBounds;
    }

    private void sampleDesktopPointer() {
        if (pointerRobot == null || animator == null) {
            return;
        }
        long now = System.nanoTime();
        if ((now - lastPointerSampleNanos) < 33_000_000L) {
            return;
        }
        lastPointerSampleNanos = now;
        try {
            Point2D pos = pointerRobot.getMousePosition();
            if (pos != null) {
                animator.updatePointer(
                    pos.getX(),
                    pos.getY(),
                    anchorScreenX,
                    anchorScreenY,
                    morphology.radius()
                );
            }
        } catch (RuntimeException ignored) {
            // Pointer query unavailable (e.g. locked desktop / UAC screen).
        }
    }

    private void persistSettings() {
        if (settingsSaveTimer != null) settingsSaveTimer.playFromStart();
    }

    private void commitSettings() {
        if (persistedSettings == null || persistedSettings.equals(settings)) return;
        try {
            CompanionSettings.saveChanges(settingsPath, persistedSettings, settings);
            persistedSettings = settings;
        } catch (IOException failure) {
            LOG.log(Level.WARNING, "Could not save Companion settings", failure);
            surfaceContent.setStatusText("Could not save settings");
        }
    }

    void shutdown() {
        if (shutdownDone) {
            return;
        }
        shutdownDone = true;
        Screen.getScreens().removeListener(screensChanged);
        cancelTimer(settingsSaveTimer);
        commitSettings();
        cancelTimer(pressHoldTimer);
        cancelTimer(singleClickTimer);
        if (pollTimeline != null) {
            pollTimeline.stop();
        }
        if (animator != null) {
            animator.stop();
        }
        activeEventRuns.clear();
        trackedOperationRuns.clear();
        fetchingResults.clear();
        nextResultAttemptAt.clear();
        sessionRunsActive = false;
        if (coreConnected) {
            gateway.emitStopBestEffort(CompanionEvents.InteractionPayload.of("stop", associatedWindow));
        }
        windowExecutor.shutdownNow();
        gateway.shutdown();
    }

    private double multiClickIntervalMillis() {
        if (cachedMultiClickMillis <= 0) {
            double nativeMs = WindowAssociation.doubleClickTimeMillis();
            cachedMultiClickMillis = nativeMs > 0 ? nativeMs : DEFAULT_MULTI_CLICK_MS;
        }
        return cachedMultiClickMillis;
    }

    private static void cancelTimer(PauseTransition timer) {
        if (timer != null) {
            timer.stop();
        }
    }

    static Screen resolveScreen(double screenX, double screenY) {
        var exact = Screen.getScreensForRectangle(screenX, screenY, 1.0, 1.0);
        if (!exact.isEmpty()) {
            return exact.getFirst();
        }
        Screen nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        for (Screen candidate : Screen.getScreens()) {
            Rectangle2D b = candidate.getBounds();
            double dx = screenX < b.getMinX() ? b.getMinX() - screenX : (screenX > b.getMaxX() ? screenX - b.getMaxX() : 0.0);
            double dy = screenY < b.getMinY() ? b.getMinY() - screenY : (screenY > b.getMaxY() ? screenY - b.getMaxY() : 0.0);
            double distSq = dx * dx + dy * dy;
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                nearest = candidate;
            }
        }
        return nearest != null ? nearest : Screen.getPrimary();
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

    private static String simpleName(String className) {
        if (className == null || className.isBlank()) {
            return "Routine";
        }
        int dot = className.lastIndexOf('.');
        return dot >= 0 && dot + 1 < className.length() ? className.substring(dot + 1) : className;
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

    WindowAssociation associatedWindow() {
        return associatedWindow;
    }

    double anchorScreenX() {
        return anchorScreenX;
    }

    double anchorScreenY() {
        return anchorScreenY;
    }
}
