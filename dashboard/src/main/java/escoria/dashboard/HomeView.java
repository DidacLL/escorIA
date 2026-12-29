package escoria.dashboard;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.CoreClient;
import escoria.protocol.OperationDTO;
import escoria.protocol.RunSummary;
import escoria.protocol.SystemResources;
import escoria.protocol.TriggerDTO;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * Calm, plain-English Home overview: Core status & hardware summary, owner-selected shortcuts
 * and expandable favorite lists (#130), active automatic rules (#171), and recent activity (#140).
 */
public class HomeView extends BorderPane {

    private record HomeSnapshot(
        RunObservation.Update runs,
        List<TriggerDTO> triggers,
        List<OperationDTO> operations,
        SystemResources resources
    ) {}

    private final DashboardOrganization organization;
    private final Label coreStatus = new Label("Checking escorIA…");
    private final Button startCore = new Button("Start");
    private final Button restartCore = new Button("Restart");
    private final Button stopCore = new Button("Stop");
    private final Button launchCompanion = new Button("Open Companion");
    private final Label statusSummary = new Label();

    private final FlowPane shortcutsFlow = new FlowPane(8, 6);
    private final Label shortcutsEmpty = new Label(
        "Pin any Operation or Routine in Playground to keep quick launch buttons here."
    );
    private final VBox favoriteListsBox = new VBox(6);
    private final Label organizationNotice = new Label();

    private final ListView<TriggerDTO> automations = new ListView<>();
    private final ListView<RunSummary> recentRuns = new ListView<>();

    private final Consumer<UUID> openRun;
    private final Consumer<String> openOperation;
    private Consumer<SystemResources> onResourcesAvailable;
    private Map<String, OperationDTO> knownOperations = Map.of();
    private boolean operationsLoaded;
    private final RunObservation runObservation = new RunObservation();
    private long activeRuns;

    private boolean observing;
    private boolean loading;
    private boolean transitioning;
    private boolean shutdownUnconfirmed;

    private final Timeline timer = new Timeline(
        new KeyFrame(Duration.seconds(1.5), event -> refresh())
    );

    public HomeView(
        Runnable openActivity,
        Runnable openConfiguration,
        Runnable openPlayground
    ) {
        this(new DashboardOrganization(), openActivity, null, openConfiguration, openPlayground, null);
    }

    HomeView(
        DashboardOrganization organization,
        Runnable openActivity,
        Consumer<UUID> openRun,
        Runnable openTriggers,
        Runnable openPlayground,
        Consumer<String> openOperation
    ) {
        this.organization = organization == null ? new DashboardOrganization() : organization;
        this.openRun = openRun;
        this.openOperation = openOperation;
        this.organization.addListener(() -> {
            rebuildOwnerShortcutsAndLists();
            automations.refresh();
            recentRuns.refresh();
        });

        coreStatus.getStyleClass().addAll("dashboard-status-pill", "status-pending");
        startCore.setMinWidth(Region.USE_PREF_SIZE);
        restartCore.setMinWidth(Region.USE_PREF_SIZE);
        stopCore.setMinWidth(Region.USE_PREF_SIZE);
        launchCompanion.setMinWidth(Region.USE_PREF_SIZE);
        launchCompanion.setOnAction(event -> launchCompanionApp());
        boolean hasCompanion = findCompanionLauncher() != null;
        launchCompanion.setVisible(hasCompanion);
        launchCompanion.setManaged(hasCompanion);

        startCore.setDisable(true);
        startCore.setOnAction(event -> launchCore());
        restartCore.setDisable(true);
        restartCore.setOnAction(event -> restartCore());
        stopCore.setDisable(true);
        stopCore.setOnAction(event -> stopCore(false));

        statusSummary.getStyleClass().add("dashboard-muted");
        statusSummary.setWrapText(true);

        var statusRow = new FlowPane(8, 6, coreStatus, startCore, restartCore, stopCore, launchCompanion);
        statusRow.setAlignment(Pos.CENTER_LEFT);
        var statusCard = new VBox(6, statusRow, statusSummary);
        statusCard.getStyleClass().add("dashboard-card");

        // Left column: Owner pinned quick actions & expandable favorite lists (#130)
        var shortcutsHeading = new Label("Pinned quick actions & lists");
        shortcutsHeading.getStyleClass().add("dashboard-section-title");
        var browseBtn = new Button("Browse all…");
        browseBtn.setMinWidth(Region.USE_PREF_SIZE);
        browseBtn.setOnAction(e -> {
            if (openPlayground != null) openPlayground.run();
        });
        var shortcutsHeader = new HBox(8, shortcutsHeading, new Region(), browseBtn);
        shortcutsHeader.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(shortcutsHeader.getChildren().get(1), Priority.ALWAYS);

        shortcutsEmpty.getStyleClass().add("dashboard-muted");
        shortcutsEmpty.setWrapText(true);

        organizationNotice.setWrapText(true);
        organizationNotice.getStyleClass().add("dashboard-muted");
        var shortcutsContent = new VBox(10, shortcutsHeader, organizationNotice, shortcutsFlow, shortcutsEmpty,
            favoriteListsBox);
        shortcutsContent.setPadding(new Insets(10));
        var shortcutsScroll = new ScrollPane(shortcutsContent);
        shortcutsScroll.setFitToWidth(true);
        shortcutsScroll.setMinWidth(240);
        rebuildOwnerShortcutsAndLists();

        // Right top: Active automatic rules (#171)
        automations.setPlaceholder(new Label("No automatic rules configured yet."));
        automations.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(TriggerDTO trigger, boolean empty) {
                super.updateItem(trigger, empty);
                if (empty || trigger == null) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                    return;
                }
                var toggle = new CheckBox();
                toggle.setSelected(trigger.enabled());
                toggle.setOnAction(e -> toggleTrigger(trigger, toggle));

                var nameLbl = new Label(trigger.name());
                nameLbl.setStyle("-fx-font-weight: bold;");

                String rule = TriggerLabels.describeRule(
                    trigger,
                    ClassNames.display(trigger.triggerClass()),
                    operationDisplayName(trigger.operationClass())
                );
                var ruleLbl = new Label(rule);
                ruleLbl.getStyleClass().add("dashboard-muted");
                ruleLbl.setWrapText(true);

                var col = new VBox(2, nameLbl, ruleLbl);
                col.setMinWidth(0);
                HBox.setHgrow(col, Priority.ALWAYS);

                var row = new HBox(10, toggle, col);
                row.setAlignment(Pos.CENTER_LEFT);
                row.setPadding(new Insets(4, 4, 4, 4));
                row.prefWidthProperty().bind(view.widthProperty().subtract(24));
                row.setMaxWidth(Double.MAX_VALUE);

                setText(null);
                setGraphic(row);
                String fullCfg = TriggerLabels.fullSummary(trigger);
                String tip = trigger.name()
                    + (fullCfg.isEmpty() ? "" : "\n" + fullCfg)
                    + "\n" + trigger.triggerClass() + " → " + trigger.operationClass();
                setTooltip(new Tooltip(tip));
            }
        });

        var triggersTitle = new Label("Automatic rules");
        triggersTitle.getStyleClass().add("dashboard-section-title");
        var manageTriggers = new Button("Manage…");
        manageTriggers.setMinWidth(Region.USE_PREF_SIZE);
        manageTriggers.setOnAction(e -> {
            if (openTriggers != null) openTriggers.run();
        });
        var triggersHeader = new HBox(8, triggersTitle, new Region(), manageTriggers);
        triggersHeader.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(triggersHeader.getChildren().get(1), Priority.ALWAYS);
        var triggersPane = new VBox(6, triggersHeader, automations);
        triggersPane.setPadding(new Insets(8));
        VBox.setVgrow(automations, Priority.ALWAYS);

        // Right bottom: Recent activity (#140)
        recentRuns.setPlaceholder(new Label("Nothing has run yet in this session."));
        recentRuns.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(RunSummary run, boolean empty) {
                super.updateItem(run, empty);
                if (empty || run == null) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                    return;
                }
                var nameLbl = new Label(operationDisplayName(run.operationClass()));
                nameLbl.setStyle("-fx-font-weight: bold;");

                String when = run.startedAt() == null ? "Queued" : RunLabels.time(run.startedAt());
                String caller = run.callerId() == null ? "" : " · " + run.callerId();
                var metaLbl = new Label(when + caller);
                metaLbl.getStyleClass().add("dashboard-muted");

                var left = new VBox(2, nameLbl, metaLbl);
                HBox.setHgrow(left, Priority.ALWAYS);

                var badge = new Label(RunLabels.state(run));
                badge.getStyleClass().addAll(
                    "result-summary-badge",
                    run.failed() ? "badge-danger"
                        : run.finishedAt() != null ? "badge-success"
                        : "badge-warning"
                );

                var row = new HBox(8, left);
                if (run.finishedAt() == null) {
                    var stopBtn = new Button("Stop");
                    stopBtn.setMinWidth(Region.USE_PREF_SIZE);
                    stopBtn.setOnAction(e -> stopRunning(run.id(), stopBtn));
                    row.getChildren().add(stopBtn);
                }
                row.getChildren().add(badge);
                row.setAlignment(Pos.CENTER_LEFT);
                row.setPadding(new Insets(4, 4, 4, 4));
                row.prefWidthProperty().bind(view.widthProperty().subtract(24));
                row.setMaxWidth(Double.MAX_VALUE);

                setText(null);
                setGraphic(row);
                setTooltip(new Tooltip(run.operationClass() + "\nDouble-click to inspect in Activity"));
            }
        });
        recentRuns.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) inspectSelectedRun();
        });
        recentRuns.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) inspectSelectedRun();
        });

        var recentTitle = new Label("Recent activity");
        recentTitle.getStyleClass().add("dashboard-section-title");
        var allActivityBtn = new Button("All activity");
        allActivityBtn.setMinWidth(Region.USE_PREF_SIZE);
        allActivityBtn.setOnAction(e -> {
            if (openActivity != null) openActivity.run();
        });
        var recentHeader = new HBox(8, recentTitle, new Region(), allActivityBtn);
        recentHeader.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(recentHeader.getChildren().get(1), Priority.ALWAYS);
        var recentPane = new VBox(6, recentHeader, recentRuns);
        recentPane.setPadding(new Insets(8));
        VBox.setVgrow(recentRuns, Priority.ALWAYS);

        var rightSplit = new SplitPane(triggersPane, recentPane);
        rightSplit.setOrientation(Orientation.VERTICAL);
        rightSplit.setDividerPositions(0.45);

        var mainSplit = new SplitPane(shortcutsScroll, rightSplit);
        mainSplit.setDividerPositions(0.36);
        VBox.setVgrow(mainSplit, Priority.ALWAYS);

        var layout = new VBox(10, statusCard, mainSplit);
        setPadding(new Insets(12));
        setCenter(layout);

        timer.setCycleCount(Timeline.INDEFINITE);
    }

    void setOnResourcesAvailable(Consumer<SystemResources> handler) {
        onResourcesAvailable = handler;
    }

    public void requestRestartCore() {
        restartCore();
    }

    private void rebuildOwnerShortcutsAndLists() {
        organizationNotice.setText(organization.loadNotice());
        organizationNotice.setManaged(!organizationNotice.getText().isEmpty());
        organizationNotice.setVisible(organizationNotice.isManaged());
        shortcutsFlow.getChildren().clear();
        List<String> shortcuts = organization.shortcuts();
        boolean hasShortcuts = !shortcuts.isEmpty();
        shortcutsFlow.setVisible(hasShortcuts);
        shortcutsFlow.setManaged(hasShortcuts);

        for (String opClass : shortcuts) {
            boolean missing = operationsLoaded && !knownOperations.containsKey(opClass);
            String label = operationDisplayName(opClass) + (missing ? " (unavailable)" : "");
            var btn = new Button(label);
            btn.getStyleClass().add("pinned-tile");
            if (missing) {
                btn.setTooltip(new Tooltip(opClass + " is not currently loaded. Click to remove shortcut."));
                btn.setOnAction(e -> changeOrganization(() -> organization.removeShortcut(opClass)));
            } else {
                btn.setTooltip(new Tooltip("Open " + opClass + " in Playground"));
                btn.setOnAction(e -> {
                    if (openOperation != null) openOperation.accept(opClass);
                });
            }
            shortcutsFlow.getChildren().add(btn);
        }

        favoriteListsBox.getChildren().clear();
        var lists = organization.favoriteLists();
        for (var entry : lists.entrySet()) {
            String listName = entry.getKey();
            var itemsBox = new VBox(4);
            for (String opClass : entry.getValue()) {
                boolean missing = operationsLoaded && !knownOperations.containsKey(opClass);
                var openBtn = new Button(operationDisplayName(opClass) + (missing ? " (unavailable)" : ""));
                openBtn.getStyleClass().add("favorite-item-btn");
                openBtn.setMaxWidth(Double.MAX_VALUE);
                openBtn.setAlignment(Pos.CENTER_LEFT);
                openBtn.setDisable(missing);
                openBtn.setTooltip(new Tooltip(opClass));
                openBtn.setOnAction(e -> {
                    if (openOperation != null) openOperation.accept(opClass);
                });
                HBox.setHgrow(openBtn, Priority.ALWAYS);

                var removeBtn = new Button("×");
                removeBtn.getStyleClass().add("subtle-action");
                removeBtn.setTooltip(new Tooltip("Remove from " + listName));
                removeBtn.setMinWidth(Region.USE_PREF_SIZE);
                removeBtn.setOnAction(e -> changeOrganization(() -> organization.removeFromList(listName, opClass)));

                var row = new HBox(6, openBtn, removeBtn);
                row.setAlignment(Pos.CENTER_LEFT);
                itemsBox.getChildren().add(row);
            }
            var pane = new TitledPane(listName + " (" + entry.getValue().size() + ")", itemsBox);
            pane.getStyleClass().add("direct-use-section");
            pane.setExpanded(true);
            favoriteListsBox.getChildren().add(pane);
        }

        boolean showEmptyHint = !hasShortcuts && lists.isEmpty();
        shortcutsEmpty.setVisible(showEmptyHint);
        shortcutsEmpty.setManaged(showEmptyHint);
    }

    private void changeOrganization(Runnable change) {
        try {
            change.run();
        } catch (java.io.UncheckedIOException failure) {
            var alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR,
                failure.getMessage());
            if (getScene() != null) alert.initOwner(getScene().getWindow());
            alert.show();
        }
    }

    private String operationDisplayName(String className) {
        OperationDTO dto = knownOperations.get(className);
        return organization.displayName(className, dto == null ? null : dto.title());
    }

    private void toggleTrigger(TriggerDTO trigger, CheckBox toggle) {
        boolean next = toggle.isSelected();
        toggle.setDisable(true);
        var task = CoreRequest.create(client -> client.setTriggerEnabled(trigger.id(), next));
        task.setOnSucceeded(e -> {
            toggle.setDisable(false);
            refresh();
        });
        task.setOnFailed(e -> {
            toggle.setSelected(trigger.enabled());
            toggle.setDisable(false);
        });
        CoreRequest.execute(task);
    }

    private void stopRunning(UUID runId, Button stopBtn) {
        stopBtn.setDisable(true);
        var task = CoreRequest.create(client -> client.stopRun(runId));
        task.setOnSucceeded(e -> refresh());
        task.setOnFailed(e -> stopBtn.setDisable(false));
        CoreRequest.execute(task);
    }

    private void inspectSelectedRun() {
        var selected = recentRuns.getSelectionModel().getSelectedItem();
        if (selected != null && openRun != null) {
            openRun.accept(selected.id());
        }
    }

    private void setCoreBadgeStyle(String styleClass) {
        coreStatus.getStyleClass().removeAll("status-online", "status-offline", "status-pending");
        coreStatus.getStyleClass().add(styleClass);
    }

    public void setObserving(boolean observing) {
        this.observing = observing;
        if (observing) {
            refresh();
            timer.play();
        } else {
            timer.stop();
        }
    }

    private void refresh() {
        if (!observing || loading || transitioning) return;
        var runRequest = runObservation.request(false, false);
        var task = CoreRequest.createInspection(client -> new HomeSnapshot(
            runRequest.execute(client),
            client.getTriggers(),
            client.getOperations(),
            client.getSystemResources()
        ));
        loading = true;

        task.setOnSucceeded(event -> {
            loading = false;
            if (transitioning) return;
            launchingUntilNanos = 0L;
            shutdownUnconfirmed = false;
            var snap = task.getValue();

            var opMap = snap.operations().stream()
                .collect(Collectors.toMap(OperationDTO::className, op -> op, (a, b) -> a));
            boolean opsChanged = !operationsLoaded || !opMap.equals(knownOperations);
            knownOperations = opMap;
            operationsLoaded = true;
            if (opsChanged) {
                rebuildOwnerShortcutsAndLists();
            }

            boolean runsChanged = runObservation.apply(snap.runs(), false);
            if (runsChanged) {
                activeRuns = runObservation.runs().stream().filter(r -> r.finishedAt() == null).count();
            }
            long enabledTriggers = snap.triggers().stream().filter(TriggerDTO::enabled).count();

            coreStatus.setText("escorIA is running");
            setCoreBadgeStyle("status-online");
            startCore.setDisable(true);
            restartCore.setDisable(false);
            stopCore.setDisable(false);

            String hw = formatResources(snap.resources());
            int totalRules = snap.triggers().size();
            int totalRuns = runObservation.runs().size();
            statusSummary.setText(
                enabledTriggers + " of " + totalRules
                    + (totalRules == 1 ? " automatic rule active" : " automatic rules active")
                    + " · " + totalRuns + (totalRuns == 1 ? " run this session" : " runs this session")
                    + (activeRuns > 0 ? " (" + activeRuns + " running)" : "")
                    + (hw.isEmpty() ? "" : " · " + hw)
            );

            if (!snap.triggers().equals(automations.getItems())) {
                automations.getItems().setAll(snap.triggers());
            }
            if (runsChanged) {
                var recent = runObservation.runs().stream().limit(15).toList();
                if (!recent.equals(recentRuns.getItems())) recentRuns.getItems().setAll(recent);
            }
            if (onResourcesAvailable != null && snap.resources() != null) {
                onResourcesAvailable.accept(snap.resources());
            }
        });

        task.setOnFailed(event -> {
            loading = false;
            if (transitioning || shutdownUnconfirmed) return;
            if (System.nanoTime() < launchingUntilNanos) return;
            coreStatus.setText("escorIA is not running");
            setCoreBadgeStyle("status-offline");
            startCore.setDisable(false);
            restartCore.setDisable(true);
            stopCore.setDisable(true);
        });

        CoreRequest.execute(task);
    }

    static String formatResources(SystemResources resources) {
        if (resources == null) return "";
        var installed = resources.installed();
        var available = resources.available();
        var parts = new java.util.ArrayList<String>();
        if (installed != null) {
            parts.add(installed.logicalProcessors() + " CPUs");
        }
        if (available != null && available.freeMemoryBytes() != null
            && installed != null && installed.memoryBytes() != null) {
            long freeGb = available.freeMemoryBytes() / (1024L * 1024L * 1024L);
            long totalGb = installed.memoryBytes() / (1024L * 1024L * 1024L);
            parts.add(freeGb + "/" + totalGb + " GiB RAM free");
        }
        String gpu = resources.gpus().isEmpty()
            ? (resources.gpuObservationComplete() ? "CPU only" : "Graphics detection pending")
            : resources.gpus().stream().map(SystemResources.Gpu::name)
                .collect(java.util.stream.Collectors.joining(" / "));
        parts.add(gpu);
        return String.join(" · ", parts);
    }

    private void restartCore() {
        stopCore(true);
    }

    private void stopCore(boolean relaunch) {
        if (transitioning) return;
        transitioning = true;
        startCore.setDisable(true);
        restartCore.setDisable(true);
        stopCore.setDisable(true);
        coreStatus.setText(relaunch ? "Restarting escorIA…" : "Stopping escorIA…");
        setCoreBadgeStyle("status-pending");

        var stopAttempted = new java.util.concurrent.atomic.AtomicBoolean();
        var task = new javafx.concurrent.Task<Void>() {
            @Override
            protected Void call() throws Exception {
                var client = new CoreClient();
                long pid;
                try {
                    CoreRequest.connectClient(client);
                    stopAttempted.set(true);
                    pid = client.stopCore();
                } finally {
                    client.disconnect();
                }
                if (pid <= 0) {
                    throw new IOException("Core did not return its process identity");
                }
                var process = ProcessHandle.of(pid);
                if (process.isPresent()) {
                    process.get().onExit().get(30, java.util.concurrent.TimeUnit.SECONDS);
                }
                return null;
            }
        };

        task.setOnSucceeded(event -> {
            CoreRequest.close();
            transitioning = false;
            shutdownUnconfirmed = false;
            if (relaunch) {
                launchCore();
            } else {
                coreStatus.setText("escorIA is stopped");
                setCoreBadgeStyle("status-offline");
                startCore.setDisable(false);
            }
        });
        task.setOnFailed(event -> {
            CoreRequest.close();
            transitioning = false;
            if (stopAttempted.get()) {
                shutdownUnconfirmed = true;
                coreStatus.setText("Shutdown not confirmed (" + task.getException().getMessage() + ")");
                setCoreBadgeStyle("status-pending");
                startCore.setDisable(false);
            } else {
                shutdownUnconfirmed = false;
                coreStatus.setText("escorIA is not running");
                setCoreBadgeStyle("status-offline");
                startCore.setDisable(false);
            }
            refresh();
        });

        var thread = new Thread(task, "Core shutdown");
        thread.setDaemon(true);
        thread.start();
    }

    private Path findCoreLauncher() {
        Path appDir = ApplicationPaths.launcherDirectory();
        Path coreExe = ApplicationPaths.findExecutable(appDir, ApplicationPaths.CORE_LAUNCHER);
        if (coreExe != null) {
            return coreExe;
        }
        return ApplicationPaths.findExecutable(appDir, ApplicationPaths.APPLICATION_LAUNCHER);
    }

    private Path findCompanionLauncher() {
        return ApplicationPaths.findExecutable(ApplicationPaths.launcherDirectory(), ApplicationPaths.COMPANION_LAUNCHER);
    }

    private void launchCompanionApp() {
        Path launcher = findCompanionLauncher();
        if (launcher == null) return;
        startProcessAsync("companion-launch", List.of(launcher.toString()), null, failure -> {
            var alert = new javafx.scene.control.Alert(
                javafx.scene.control.Alert.AlertType.ERROR,
                "Could not open Companion: " + failure.getMessage()
            );
            if (getScene() != null) alert.initOwner(getScene().getWindow());
            alert.show();
        });
    }

    private long launchingUntilNanos;

    private void launchCore() {
        Path launcher = findCoreLauncher();
        if (launcher == null) {
            coreStatus.setText("Launcher not found in " + ApplicationPaths.launcherDirectory());
            setCoreBadgeStyle("status-offline");
            startCore.setDisable(false);
            return;
        }
        Path application = ApplicationPaths.findExecutable(ApplicationPaths.launcherDirectory(), ApplicationPaths.APPLICATION_LAUNCHER);
        var command = application == null ? List.of(launcher.toString())
            : List.of(application.toString(), ApplicationPaths.CORE_ONLY_ARGUMENT);
        launchingUntilNanos = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
        coreStatus.setText("Starting escorIA…");
        setCoreBadgeStyle("status-pending");
        startCore.setDisable(true);
        startProcessAsync("core-launch", command, null, failure -> {
            launchingUntilNanos = 0L;
            coreStatus.setText("Failed to start (" + failure.getMessage() + ")");
            setCoreBadgeStyle("status-offline");
            startCore.setDisable(false);
        });
    }

    static ProcessBuilder processBuilder(List<String> command) {
        Path root = ApplicationPaths.ROOT.toAbsolutePath().normalize();
        var builder = new ProcessBuilder(command)
            .directory(root.toFile())
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().put("ESCORIA_ROOT", root.toString());
        return builder;
    }

    private static void startProcessAsync(String threadName, List<String> command,
                                          Runnable onStarted, Consumer<IOException> onFailed) {
        Thread.ofPlatform().daemon().name(threadName).start(() -> {
            try {
                Path root = ApplicationPaths.ROOT.toAbsolutePath().normalize();
                Files.createDirectories(root);
                processBuilder(command).start();
                if (onStarted != null) javafx.application.Platform.runLater(onStarted);
            } catch (IOException failure) {
                if (onFailed != null) javafx.application.Platform.runLater(() -> onFailed.accept(failure));
            }
        });
    }
}
