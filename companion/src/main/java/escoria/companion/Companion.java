package escoria.companion;

import escoria.companion.CompanionSurfaceContent.Mode;
import escoria.companion.UnfoldGeometry.StageBounds;
import escoria.protocol.ApplicationPaths;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import escoria.protocol.TriggerDTO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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
    private static final double DEFAULT_EDGE_INSET = 28.0;
    private static final double ENVELOPE_PANEL_WIDTH = 340.0;
    private static final double ENVELOPE_PANEL_HEIGHT = 340.0;
    private static final double FIXED_STAGE_PADDING = 28.0;
    private static final double BADGE_MARGIN = 2.0;
    private static final double BADGE_GAP = 4.0;
    private static final double MIN_BADGE_HEIGHT = 18.0;
    private static final double DRAG_THRESHOLD_PX = 4.0;
    private static final double WINDOW_CORNER_SNAP_PX = 56.0;
    private static final double BRIEF_AUTO_RETRACT_SECONDS = 4.2;
    private static final double PRESS_HOLD_MS = 420.0;
    private static final double SINGLE_CLICK_DELAY_MS = 230.0;
    private static final double POLL_INTERVAL_SECONDS = 1.2;

    private final CompanionCoreGateway gateway;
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
    private PauseTransition pressHoldTimer;
    private PauseTransition singleClickTimer;
    private Robot pointerRobot;
    private long lastPointerSampleNanos;

    private boolean coreConnected;
    private boolean startupEventEmitted;
    private boolean shutdownDone;
    private List<Notification> latestPending = List.of();
    private List<OperationDTO> latestOperations = List.of();
    private List<TriggerDTO> latestTriggers = List.of();
    private final Set<UUID> trackedRuns = new HashSet<>();
    private final Set<UUID> completedTrackedRuns = new HashSet<>();
    private WindowAssociation associatedWindow;
    private String lastRunTitle = "";
    private String lastRunDetail = "";

    private double anchorScreenX;
    private double anchorScreenY;
    private boolean primaryPressed;
    private boolean draggedDuringPress;
    private boolean pressHoldTriggered;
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

        morphology = settings.morphology();
        initializeAnchor();
        quadrant = UnfoldQuadrant.forScreenPoint(
            anchorScreenX,
            anchorScreenY,
            resolveScreen(anchorScreenX, anchorScreenY).getVisualBounds()
        );

        view = new CompanionCreatureView(morphology, quadrant);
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
        } catch (Throwable ignored) {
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
        stage.show();

        animator.playOnce(CompanionGesture.WAKE, 0.9, () -> animator.setAmbientGesture(CompanionGesture.IDLE));
        animator.start();

        pollTimeline = new Timeline(new KeyFrame(Duration.seconds(POLL_INTERVAL_SECONDS), event -> pollCore()));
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
        surfaceContent.setOnOpenSearch(this::openSearchSurface);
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
        surfaceContent.setOnOpacityPreview(value -> {
            if (stage != null) {
                stage.setOpacity(CompanionSettings.clampOpacity(value));
            }
        });
        surfaceContent.setOnOpacityCommit(value -> {
            double clamped = CompanionSettings.clampOpacity(value);
            if (stage != null) {
                stage.setOpacity(clamped);
            }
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
        messageBadge.setOnAction(event -> openPresentSurface());
    }

    private void updateBadgeStyle() {
        messageBadge.setStyle(String.format(
            Locale.ROOT,
            "-fx-background-color: %s; -fx-text-fill: %s; -fx-border-color: %s; "
                + "-fx-border-width: 1px; -fx-background-radius: 0; -fx-border-radius: 0; "
                + "-fx-font-size: 10px; -fx-font-weight: bold; -fx-padding: 2px 6px;",
            morphology.pupilColorHex(),
            CompanionColors.LIGHT_INK_HEX,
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
                    openMenuSurface();
                    event.consume();
                    return;
                }
                if (event.getButton() != MouseButton.PRIMARY) {
                    return;
                }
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
                        emitInteractionEvent(CompanionEvents.PRESS_AND_HOLD, "press_and_hold", false);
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

                if (pressHoldTriggered) {
                    animator.endHold();
                    event.consume();
                    return;
                }
                if (draggedDuringPress) {
                    animator.endHold();
                    handleDropAssociation(event.isAltDown() || event.isShiftDown());
                    settings = settings.withAnchor(anchorScreenX, anchorScreenY);
                    persistSettings();
                    updateStageBounds();
                    event.consume();
                    return;
                }
                event.consume();
            });

            hitNode.setOnMouseClicked(event -> {
                if (event.getButton() != MouseButton.PRIMARY || draggedDuringPress || pressHoldTriggered) {
                    return;
                }
                if (event.getClickCount() == 1) {
                    if (animator.isSurfaceTargetOpen()) {
                        retractSurface();
                        event.consume();
                        return;
                    }
                    animator.playOnce(CompanionGesture.CLICK, 0.75, null);
                    cancelTimer(singleClickTimer);
                    singleClickTimer = new PauseTransition(Duration.millis(SINGLE_CLICK_DELAY_MS));
                    singleClickTimer.setOnFinished(done ->
                        emitInteractionEvent(CompanionEvents.CLICK, "click", false)
                    );
                    singleClickTimer.playFromStart();
                } else if (event.getClickCount() == 2) {
                    cancelTimer(singleClickTimer);
                    animator.playOnce(CompanionGesture.DOUBLE_CLICK, 0.9, null);
                    emitInteractionEvent(CompanionEvents.DOUBLE_CLICK, "double_click", true);
                }
                event.consume();
            });
        }

        view.getBriefHitArea().setCursor(Cursor.HAND);
        view.getBriefHitArea().setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                if (!lastRunDetail.isBlank() || !latestPending.isEmpty()) {
                    if (!lastRunDetail.isBlank()) {
                        surfaceContent.showRunResult(lastRunTitle, lastRunDetail);
                    }
                    openPresentSurface();
                } else {
                    retractSurface();
                }
                event.consume();
            }
        });
    }

    private void handleDropAssociation(boolean explicitAttachModifier) {
        Screen screen = resolveScreen(anchorScreenX, anchorScreenY);
        double scaleX = screen.getOutputScaleX();
        double scaleY = screen.getOutputScaleY();
        int physicalX = (int) Math.round(anchorScreenX * scaleX);
        int physicalY = (int) Math.round(anchorScreenY * scaleY);

        Optional<WindowAssociation> targetOpt = WindowAssociation.windowAtPoint(
            physicalX,
            physicalY,
            ProcessHandle.current().pid()
        );
        if (targetOpt.isEmpty()) {
            if (associatedWindow != null) {
                setAssociatedWindow(null, true);
            }
            return;
        }
        WindowAssociation target = targetOpt.get();
        double cornerSnapPhysical = WINDOW_CORNER_SNAP_PX * Math.max(scaleX, scaleY);
        if (explicitAttachModifier || target.isNearCorner(physicalX, physicalY, cornerSnapPhysical)) {
            double[] corner = target.nearestCorner(physicalX, physicalY);
            Rectangle2D vb = screen.getVisualBounds();
            double r = morphology.radius();
            anchorScreenX = clampXToBounds(corner[0] / scaleX, vb, r);
            anchorScreenY = clampYToBounds(corner[1] / scaleY, vb, r);
            setAssociatedWindow(target, true);
        } else if (associatedWindow != null && associatedWindow.windowHandle() != target.windowHandle()) {
            setAssociatedWindow(null, true);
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
                window == null ? "window_detached" : "window_associated",
                false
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
            (ops, triggers) -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                latestOperations = ops;
                latestTriggers = triggers;
                if (surfaceContent.getMode() == Mode.MENU || surfaceContent.getMode() == Mode.SEARCH) {
                    refreshMenuContext();
                    refreshSearchResults(surfaceContent.getSearchQuery());
                }
            }),
            error -> {}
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
        view.setPanelSizeOverride(340.0, 340.0);
        surfaceContent.syncQuadrant(quadrant);
        surfaceContent.syncFrom(settings);
        surfaceContent.setMode(Mode.APPEARANCE);
        animator.openSurface(CompanionGesture.PRESENT);
        updateStageBounds();
        focusStageForOpenSurface();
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
        view.clearPanelSizeOverride();
        view.setBriefMessage(message);
        if (!animator.isSurfaceTargetOpen() || animator.getActiveSurface() == CompanionGesture.COMMUNICATE) {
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
        surfaceContent.updateMenuContext(
            associatedWindow,
            latestPending.size(),
            latestTriggers,
            trigger -> {
                String eventName = trigger.config() != null && trigger.config().get("eventName") != null
                    ? trigger.config().get("eventName").asString()
                    : null;
                if (eventName != null && !eventName.isBlank()) {
                    retractSurface();
                    emitInteractionEvent(eventName, "menu_trigger", false);
                }
            }
        );
    }

    private List<CompanionSearchIndex.Entry> buildMenuSearchEntries() {
        var entries = new ArrayList<CompanionSearchIndex.Entry>();
        entries.add(new CompanionSearchIndex.Entry(
            CompanionSearchIndex.EntryKind.MENU_ACTION,
            "action.dashboard",
            "Open Dashboard",
            "Control panel, triggers & Routine authoring",
            "dashboard settings triggers routines control panel",
            null,
            null
        ));
        entries.add(new CompanionSearchIndex.Entry(
            CompanionSearchIndex.EntryKind.MENU_ACTION,
            "action.messages",
            "Messages & Notifications",
            latestPending.isEmpty() ? "View pending messages" : latestPending.size() + " pending",
            "messages notifications replies questions",
            null,
            null
        ));
        entries.add(new CompanionSearchIndex.Entry(
            CompanionSearchIndex.EntryKind.MENU_ACTION,
            "action.appearance",
            "Appearance & Morphology",
            "Body, eye, pupil shapes, colours & shadows",
            "appearance morphology shapes colors shadows opacity always on top",
            null,
            null
        ));
        if (associatedWindow != null) {
            entries.add(new CompanionSearchIndex.Entry(
                CompanionSearchIndex.EntryKind.MENU_ACTION,
                "action.detach",
                "Detach Window",
                "Currently attached to " + associatedWindow.shortLabel(),
                "detach window unattach release",
                null,
                null
            ));
        }
        return entries;
    }

    private void refreshSearchResults(String query) {
        List<CompanionSearchIndex.Entry> ranked = CompanionSearchIndex.rank(
            query,
            buildMenuSearchEntries(),
            latestTriggers,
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
            case CONFIGURED_TRIGGER -> {
                TriggerDTO trigger = entry.trigger();
                if (trigger != null && trigger.config() != null && trigger.config().get("eventName") != null) {
                    String eventName = trigger.config().get("eventName").asString();
                    if (eventName != null && !eventName.isBlank()) {
                        retractSurface();
                        emitInteractionEvent(eventName, "search_trigger", false);
                        return;
                    }
                }
                if (entry.operation() != null) {
                    invokeOperationFromSearch(entry.operation());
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
        if (inputType == null || "java.lang.Void".equals(inputType.name())) {
            retractSurface();
            runTrackedOperation(op, null);
            return;
        }
        if ("java.lang.String".equals(inputType.name())) {
            surfaceContent.showOperationInputForm(op, "Text input", "");
            return;
        }
        if (inputType.fields() != null && inputType.fields().size() == 1
            && "java.lang.String".equals(inputType.fields().getFirst().type().name())) {
            String fieldName = inputType.fields().getFirst().name();
            surfaceContent.showOperationInputForm(op, fieldName, "");
            return;
        }
        // Complex input contract: open Dashboard or inform clearly without turning Companion into Playground.
        showBriefMessage("Configure input in Dashboard");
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
                trackedRuns.add(runId);
                lastRunTitle = label;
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
                    showBriefMessage("No prompt Routine bound");
                } else {
                    trackedRuns.addAll(runIds);
                    lastRunTitle = "Prompt";
                    animator.setAmbientGesture(CompanionGesture.ACTIVITY);
                    pollCore();
                }
            }),
            error -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                animator.playOnce(CompanionGesture.SCEPTICAL, 1.6, null);
            })
        );
    }

    private void emitInteractionEvent(String eventName, String interaction, boolean openPresentIfUnhandled) {
        var payload = CompanionEvents.InteractionPayload.of(interaction, associatedWindow);
        gateway.submitEmitEvent(
            eventName,
            payload,
            runIds -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                if (!runIds.isEmpty()) {
                    trackedRuns.addAll(runIds);
                    lastRunTitle = interaction;
                    animator.setAmbientGesture(CompanionGesture.ACTIVITY);
                    pollCore();
                } else if (openPresentIfUnhandled) {
                    openPresentSurface();
                }
            }),
            error -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                if (openPresentIfUnhandled) {
                    openPresentSurface();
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
                latestPending = snapshot.notifications();
                latestTriggers = snapshot.triggers();
                latestOperations = snapshot.operations();

                if (!startupEventEmitted) {
                    startupEventEmitted = true;
                    emitInteractionEvent(CompanionEvents.STARTUP, "startup", false);
                } else if (reconnected) {
                    animator.playOnce(CompanionGesture.ATTENTION, 1.2, null);
                }

                surfaceContent.setStatusText("Core connected");
                surfaceContent.updateNotifications(latestPending, this::handleNotificationResponse);
                refreshMenuContext();

                observeSessionRuns(snapshot.sessionRuns());
                updateStageBounds();
            }),
            error -> Platform.runLater(() -> {
                if (gateway.isShutdown()) {
                    return;
                }
                coreConnected = false;
                surfaceContent.setStatusText("Core unavailable");
                animator.setAmbientGesture(CompanionGesture.DISCONNECT);
            })
        );
    }

    private void observeSessionRuns(List<RunSummary> sessionRuns) {
        boolean anyRunning = false;
        for (RunSummary summary : sessionRuns) {
            if (summary.finishedAt() == null) {
                anyRunning = true;
            } else if (trackedRuns.contains(summary.id()) && completedTrackedRuns.add(summary.id())) {
                trackedRuns.remove(summary.id());
                fetchCompletedTrackedRun(summary);
            }
        }
        updateAmbientFromState(anyRunning);
    }

    private boolean hasActiveSessionRuns() {
        return !trackedRuns.isEmpty();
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

    private void fetchCompletedTrackedRun(RunSummary summary) {
        gateway.submitFetchRun(
            summary.id(),
            dto -> Platform.runLater(() -> {
                if (gateway.isShutdown() || dto == null) {
                    return;
                }
                presentRunOutcome(dto);
            }),
            error -> {}
        );
    }

    private void presentRunOutcome(RunDTO dto) {
        if (dto.exception() != null && !dto.exception().isBlank()) {
            animator.playOnce(CompanionGesture.FAILURE, 1.8, null);
            lastRunTitle = simpleName(dto.operationClass()) + " failed";
            lastRunDetail = dto.exception();
            showBriefMessage(lastRunTitle);
            return;
        }
        animator.playOnce(CompanionGesture.SUCCESS, 1.6, null);
        String outputText = dto.output() == null || dto.output().isNull()
            ? "Completed"
            : (dto.output().isString() ? dto.output().asString() : dto.output().toString());
        lastRunTitle = simpleName(dto.operationClass());
        lastRunDetail = outputText;

        String brief = outputText.replace('\n', ' ').strip();
        if (brief.length() > 36) {
            brief = brief.substring(0, 35) + "…";
        }
        showBriefMessage(brief.isEmpty() ? "Routine complete." : brief);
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
                new ProcessBuilder(launcher.toString()).start();
                showBriefMessage("Opening Dashboard…");
                return;
            } catch (IOException ignored) {
                // Fall through to status message below.
            }
        }
        showBriefMessage("Start Dashboard separately");
    }

    private static Path resolveDashboardLauncher() {
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null && !appPath.isBlank()) {
            Path sibling = Path.of(appPath).toAbsolutePath().getParent();
            if (sibling != null) {
                Path candidate = sibling.resolve("escorIA-dashboard.exe");
                if (Files.isRegularFile(candidate)) {
                    return candidate;
                }
            }
        }
        Path rootCandidate = ApplicationPaths.ROOT.resolve("escorIA-dashboard.exe");
        return Files.isRegularFile(rootCandidate) ? rootCandidate : null;
    }

    private void updateStageBounds() {
        if (view == null || animator == null) {
            return;
        }
        if (animator.isSurfaceRetracted() && !primaryPressed) {
            UnfoldQuadrant nextQuadrant = UnfoldQuadrant.forScreenPoint(
                anchorScreenX,
                anchorScreenY,
                resolveScreen(anchorScreenX, anchorScreenY).getVisualBounds()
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
            }
            messageBadge.applyCss();
            messageBadge.autosize();
            badgeW = Math.max(messageBadge.getWidth(), messageBadge.prefWidth(-1));
            badgeH = Math.max(messageBadge.getHeight(), messageBadge.prefHeight(-1));
        }

        view.setAnchorScreen(anchorScreenX, anchorScreenY);
        StageBounds sb = view.getCurrentFrame().stageBounds();
        if (stage != null) {
            if (Math.abs(stage.getX() - sb.stageX()) > 0.25) {
                stage.setX(sb.stageX());
            }
            if (Math.abs(stage.getY() - sb.stageY()) > 0.25) {
                stage.setY(sb.stageY());
            }
            if (Math.abs(stage.getWidth() - sb.stageWidth()) > 0.25) {
                stage.setWidth(sb.stageWidth());
            }
            if (Math.abs(stage.getHeight() - sb.stageHeight()) > 0.25) {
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

        Rectangle2D vb = resolveScreen(anchorScreenX, anchorScreenY).getVisualBounds();
        boolean placeBelow = (anchorScreenY + r + BADGE_GAP + badgeH + BADGE_MARGIN) <= vb.getMaxY();
        double maxY = Math.max(BADGE_MARGIN, sb.stageHeight() - badgeH - BADGE_MARGIN);
        double desiredY = placeBelow
            ? sb.centerY() + r + BADGE_GAP
            : sb.centerY() - r - BADGE_GAP - badgeH;
        double clampedY = Math.max(BADGE_MARGIN, Math.min(maxY, desiredY));
        messageBadge.relocate(clampedX, clampedY);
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
        } catch (Throwable ignored) {
            // Pointer query unavailable (e.g. locked desktop / UAC screen).
        }
    }

    private void persistSettings() {
        try {
            CompanionSettings.save(settingsPath, settings);
        } catch (IOException failure) {
            surfaceContent.setStatusText("Could not save settings");
        }
    }

    void shutdown() {
        if (shutdownDone) {
            return;
        }
        shutdownDone = true;
        cancelTimer(pressHoldTimer);
        cancelTimer(singleClickTimer);
        if (pollTimeline != null) {
            pollTimeline.stop();
        }
        if (animator != null) {
            animator.stop();
        }
        if (coreConnected) {
            gateway.emitStopBestEffort(CompanionEvents.InteractionPayload.of("stop", associatedWindow));
        }
        gateway.shutdown();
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
        var nearby = Screen.getScreensForRectangle(screenX - 1.0, screenY - 1.0, 2.0, 2.0);
        if (!nearby.isEmpty()) {
            return nearby.getFirst();
        }
        return Screen.getPrimary();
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
