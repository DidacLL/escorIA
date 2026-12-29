package escoria.dashboard;

import escoria.protocol.RunSummary;
import escoria.protocol.RunDTO;
import escoria.protocol.CoreClient;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import tools.jackson.databind.JsonNode;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/** Continuous Run inspection alongside the Core log console. */
public class ActivityView extends BorderPane {

    private final TreeItem<RunSummary> root = new TreeItem<>();
    private final TreeView<RunSummary> runs = new TreeView<>(root);
    private final Map<String, TreeItem<RunSummary>> items = new HashMap<>();
    private final BorderPane contentHost = new BorderPane();
    private final SplitPane runsWorkspace;
    private final ToggleButton runsModeBtn = new ToggleButton("Runs");
    private final ToggleButton logsModeBtn = new ToggleButton("Logs");
    private final LogView logs = new LogView();
    private final RunLabels labels;
    private final RunDetails details;
    private final Label status = new Label();
    private final ComboBox<String> runSelection = new ComboBox<>();
    private final ComboBox<String> stateFilter = new ComboBox<>();
    private final TextField searchField = new TextField();
    private final Button stopRun = new Button("Stop Run");
    private final Button compare = new Button("Compare");
    private final Consumer<UUID> openInComparison;
    private final RunObservation runObservation = new RunObservation();
    private List<RunSummary> lastDisplayed = List.of();
    private UUID pendingSelectRun;

    private boolean loadingRuns;
    private boolean loadingDetails;
    private boolean loadingLabels;
    private boolean reloadRequested = true;
    private boolean observing;
    private boolean updatingTree;
    private RunSummary inspected;

    private final Timeline timer = new Timeline(
        new KeyFrame(Duration.millis(250), event -> refresh())
    );

    public ActivityView(Consumer<UUID> openInComparison, Consumer<RunDTO> reuseInput) {
        this(openInComparison, reuseInput, null);
    }

    ActivityView(
        Consumer<UUID> openInComparison,
        Consumer<RunDTO> reuseInput,
        DashboardOrganization organization
    ) {
        this.openInComparison = openInComparison;
        this.labels = new RunLabels(organization);
        this.details = new RunDetails(labels);
        if (organization != null) {
            organization.addListener(() -> {
                runs.refresh();
                inspected = null;
                refreshDetails();
            });
        }
        details.setOnReuseInput(reuseInput);
        root.setExpanded(true);
        runs.setShowRoot(false);
        runs.setCellFactory(view -> new TreeCell<>() {
            @Override
            protected void updateItem(RunSummary run, boolean empty) {
                super.updateItem(run, empty);
                setText(empty || run == null ? null :
                    labels.title(run.operationClass()) + "\n"
                    + RunLabels.state(run) + " · " + RunLabels.time(run.startedAt()));
                setTooltip(empty || run == null ? null
                    : new Tooltip(run.operationClass() + "\nRun: " + run.id()
                        + (run.callerId() == null ? "" : "\nCalled by: " + run.callerId())));
            }
        });

        runs.getSelectionModel().selectedItemProperty()
            .addListener((observable, previous, selected) -> {
                if (updatingTree) return;
                inspected = null;
                compare.setDisable(selected == null);
                updateStopRunState();
                details.clear();
                refreshDetails();
            });

        runSelection.getItems().addAll("Session Runs", "All Runs");
        runSelection.setValue("Session Runs");
        runSelection.setOnAction(event -> requestReload());

        stateFilter.getItems().addAll("All states", "Running", "Completed", "Failed");
        stateFilter.setValue("All states");
        stateFilter.setOnAction(event -> applyFilter());

        searchField.setPromptText("Filter Runs…");
        searchField.textProperty().addListener((obs, prev, val) -> applyFilter());

        var refresh = new Button("Refresh");
        refresh.setMinWidth(Region.USE_PREF_SIZE);
        refresh.setOnAction(event -> {
            refreshLabels();
            requestReload();
        });

        stopRun.setMinWidth(Region.USE_PREF_SIZE);
        stopRun.setDisable(true);
        stopRun.setTooltip(new Tooltip("Interrupt the selected running Run without affecting unrelated Runs."));
        stopRun.setOnAction(event -> stopSelectedRun());

        compare.setMinWidth(Region.USE_PREF_SIZE);
        compare.setDisable(true);
        compare.setOnAction(event -> {
            var selected = runs.getSelectionModel().getSelectedItem();
            if (selected != null && openInComparison != null) {
                openInComparison.accept(selected.getValue().id());
            }
        });

        var toolbar = new FlowPane(8, 4, runSelection, stateFilter, refresh, stopRun, compare);
        var controls = new VBox(6, toolbar, searchField);
        controls.setPadding(new Insets(0, 0, 6, 0));

        var history = new BorderPane();
        history.setMinWidth(0);
        history.setMinHeight(0);
        history.setTop(controls);
        history.setCenter(runs);

        details.setMinWidth(0);
        details.setMinHeight(0);

        runsWorkspace = new SplitPane(history, details);
        runsWorkspace.setDividerPositions(0.32);
        runsWorkspace.setMinHeight(0);

        var modeGroup = new ToggleGroup();
        runsModeBtn.setToggleGroup(modeGroup);
        logsModeBtn.setToggleGroup(modeGroup);
        runsModeBtn.setSelected(true);
        runsModeBtn.setMinWidth(Region.USE_PREF_SIZE);
        logsModeBtn.setMinWidth(Region.USE_PREF_SIZE);
        modeGroup.selectedToggleProperty().addListener((o, prev, sel) -> {
            if (sel == null) {
                runsModeBtn.setSelected(true);
                return;
            }
            boolean showLogs = sel == logsModeBtn;
            contentHost.setCenter(showLogs ? logs : runsWorkspace);
            logs.setObserving(observing && showLogs);
            if (!showLogs) refresh();
        });

        var modeBar = new HBox(6, runsModeBtn, logsModeBtn);
        modeBar.setPadding(new Insets(0, 0, 8, 0));

        contentHost.setCenter(runsWorkspace);

        setPadding(new Insets(8));
        setTop(modeBar);
        setCenter(contentHost);
        setBottom(status);
        timer.setCycleCount(Timeline.INDEFINITE);
    }

    public void setOnReuseValue(Consumer<JsonNode> reuseValue) {
        details.setOnReuseValue(reuseValue);
    }

    /** Selects the given Run in the Activity tree, clearing active filters if needed. */
    public void selectRun(UUID id) {
        if (id == null) return;
        runsModeBtn.setSelected(true);
        pendingSelectRun = id;
        var existing = items.get(id.toString());
        if (existing == null && isFiltering()) {
            searchField.clear();
            stateFilter.setValue("All states");
            existing = items.get(id.toString());
        }
        if (existing != null) {
            runs.getSelectionModel().select(existing);
            int row = runs.getRow(existing);
            if (row >= 0) runs.scrollTo(row);
            pendingSelectRun = null;
            refreshDetails();
        } else {
            requestReload();
        }
    }

    public void setObserving(boolean observing) {
        this.observing = observing;
        logs.setObserving(observing && logsModeBtn.isSelected());
        if (observing) {
            refreshLabels();
            refresh();
            timer.play();
        } else {
            timer.stop();
        }
    }

    private void requestReload() {
        reloadRequested = true;
        inspected = null;
        refresh();
    }

    private void refreshLabels() {
        if (loadingLabels) return;
        loadingLabels = true;
        long generation = CoreRequest.connectionGeneration();
        var task = CoreRequest.createInspection(CoreClient::getOperations);
        task.setOnSucceeded(event -> {
            loadingLabels = false;
            labelsGeneration = generation;
            labels.update(task.getValue());
            runs.refresh();
            inspected = null;
            refreshDetails();
        });
        task.setOnFailed(event -> loadingLabels = false);
        CoreRequest.execute(task);
    }

    private long labelsGeneration = -1;
    private long lastUnchangedDetailRefreshNanos;

    private void refresh() {
        if (!observing || logsModeBtn.isSelected() || loadingRuns) {
            return;
        }
        if (labelsGeneration != CoreRequest.connectionGeneration()) {
            refreshLabels();
        }

        boolean replace = reloadRequested;
        reloadRequested = false;
        boolean history = "All Runs".equals(runSelection.getValue());

        var task = CoreRequest.createInspection(runObservation.request(history, replace));

        loadingRuns = true;
        task.setOnSucceeded(event -> {
            loadingRuns = false;
            if (!reloadRequested) {
                var update = task.getValue();
                boolean changed = runObservation.apply(update, history);
                if (changed) {
                    List<RunSummary> filtered = filterSummaries(runObservation.runs());
                    if (update.reset() || !filtered.equals(lastDisplayed)) {
                        updateRuns(filtered, update.reset() || isFiltering());
                        lastDisplayed = filtered;
                    }
                }
                if (pendingSelectRun != null) {
                    var target = items.get(pendingSelectRun.toString());
                    if (target != null) {
                        runs.getSelectionModel().select(target);
                        int row = runs.getRow(target);
                        if (row >= 0) runs.scrollTo(row);
                        pendingSelectRun = null;
                    }
                }
                status.setText("");
                updateStopRunState();
                long now = System.nanoTime();
                if (changed || now - lastUnchangedDetailRefreshNanos >= java.util.concurrent.TimeUnit.SECONDS.toNanos(1)) {
                    lastUnchangedDetailRefreshNanos = now;
                    refreshDetails();
                }
            }
            if (reloadRequested) {
                refresh();
            }
        });
        task.setOnFailed(event -> {
            loadingRuns = false;
            reloadRequested = true;
            status.setText("Core is not reachable. Start Core from Home to inspect Runs.");
        });

        CoreRequest.execute(task);
    }

    private void updateStopRunState() {
        var selected = runs.getSelectionModel().getSelectedItem();
        stopRun.setDisable(selected == null || selected.getValue() == null || selected.getValue().finishedAt() != null);
    }

    private void stopSelectedRun() {
        var selected = runs.getSelectionModel().getSelectedItem();
        if (selected == null || selected.getValue() == null || selected.getValue().finishedAt() != null) return;
        UUID id = selected.getValue().id();
        stopRun.setDisable(true);
        var task = CoreRequest.create(client -> client.stopRun(id));
        task.setOnSucceeded(event -> {
            status.setText(task.getValue() ? "Stop requested for Run " + id : "Run " + id + " is no longer running.");
            refresh();
        });
        task.setOnFailed(event -> {
            status.setText("Could not stop Run: " + task.getException().getMessage());
            updateStopRunState();
        });
        CoreRequest.execute(task);
    }

    private boolean isFiltering() {
        String query = searchField.getText() == null ? "" : searchField.getText().strip();
        String state = stateFilter.getValue();
        return !query.isEmpty() || (state != null && !"All states".equals(state));
    }

    private void applyFilter() {
        List<RunSummary> filtered = filterSummaries(runObservation.runs());
        updateRuns(filtered, true);
        lastDisplayed = filtered;
    }

    private List<RunSummary> filterSummaries(List<RunSummary> source) {
        String query = searchField.getText() == null ? "" : searchField.getText().strip().toLowerCase(Locale.ROOT);
        String state = stateFilter.getValue();
        if (query.isEmpty() && (state == null || "All states".equals(state))) return source;
        return source.stream().filter(run -> {
            if ("Running".equals(state) && run.finishedAt() != null) return false;
            if ("Completed".equals(state) && (run.finishedAt() == null || run.failed())) return false;
            if ("Failed".equals(state) && !run.failed()) return false;
            if (query.isEmpty()) return true;
            String title = labels.title(run.operationClass()).toLowerCase(Locale.ROOT);
            String cls = run.operationClass() == null ? "" : run.operationClass().toLowerCase(Locale.ROOT);
            String caller = run.callerId() == null ? "" : run.callerId().toLowerCase(Locale.ROOT);
            return title.contains(query) || cls.contains(query) || caller.contains(query)
                || run.id().toString().toLowerCase(Locale.ROOT).contains(query);
        }).toList();
    }

    private void updateRuns(List<RunSummary> available, boolean replace) {
        var selected = runs.getSelectionModel().getSelectedItem();
        boolean changed = replace;

        for (var run : available) {
            var item = items.get(run.id().toString());
            if (item == null) {
                item = new TreeItem<>(run);
                item.setExpanded(true);
                items.put(run.id().toString(), item);
                changed = true;
            } else if (!run.equals(item.getValue())) {
                item.setValue(run);
                changed = true;
            }
        }

        if (!changed) {
            return;
        }

        updatingTree = true;
        try {
            if (replace) {
                var retained = available.stream()
                    .map(run -> run.id().toString())
                    .collect(java.util.stream.Collectors.toSet());
                items.entrySet().removeIf(entry -> {
                    if (retained.contains(entry.getKey())) {
                        return false;
                    }
                    var item = entry.getValue();
                    if (item.getParent() != null) {
                        item.getParent().getChildren().remove(item);
                    }
                    return true;
                });
            }

            for (var item : items.values()) {
                var callerId = item.getValue().callerId();
                var parent = callerId == null ? null : items.get(callerId);
                // Caller labels need not identify a displayed Run.
                if (parent == null || parent == item) {
                    parent = root;
                }
                // Do not attach a node below itself through a malformed caller chain.
                for (var ancestor = parent; ancestor != null; ancestor = ancestor.getParent()) {
                    if (ancestor == item) {
                        parent = root;
                        break;
                    }
                }
                if (item.getParent() != parent) {
                    if (item.getParent() != null) {
                        item.getParent().getChildren().remove(item);
                    }
                    parent.getChildren().add(item);
                }
            }

            var order = Comparator.comparing(
                (TreeItem<RunSummary> item) -> item.getValue().startedAt(),
                Comparator.nullsFirst(Comparator.reverseOrder())
            ).thenComparing(item -> item.getValue().id());

            sortChildren(root, order);
            for (var item : items.values()) {
                sortChildren(item, order);
            }

            if (selected != null
                && items.containsKey(selected.getValue().id().toString())
                && runs.getSelectionModel().getSelectedItem() != selected
                && runs.getRow(selected) >= 0) {
                runs.getSelectionModel().select(selected);
            }
        } finally {
            updatingTree = false;
        }
        TreeItem<RunSummary> after = runs.getSelectionModel().getSelectedItem();
        if (after != selected) {
            inspected = null;
            compare.setDisable(after == null);
            updateStopRunState();
            details.clear();
            refreshDetails();
        }
    }

    private void sortChildren(
        TreeItem<RunSummary> parent, Comparator<TreeItem<RunSummary>> order
    ) {
        var sorted = new ArrayList<>(parent.getChildren());
        sorted.sort(order);
        if (!sorted.equals(parent.getChildren())) {
            javafx.collections.FXCollections.sort(parent.getChildren(), order);
        }
    }

    private void refreshDetails() {
        if (!observing || logsModeBtn.isSelected() || loadingDetails) {
            return;
        }
        var selected = runs.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        var summary = selected.getValue();
        // Completed details need not be transferred again on every poll.
        if (summary.finishedAt() != null && summary.equals(inspected)) {
            return;
        }
        UUID id = summary.id();
        var task = CoreRequest.createInspection(client -> client.getRun(id));
        loadingDetails = true;
        task.setOnSucceeded(event -> {
            loadingDetails = false;
            var current = runs.getSelectionModel().getSelectedItem();
            if (current != null && current.getValue().id().equals(id)) {
                details.show(task.getValue());
                inspected = task.getValue() == null ? null : summary;
            } else {
                refreshDetails();
            }
        });
        task.setOnFailed(event -> {
            loadingDetails = false;
            status.setText("Could not load Run details: " + task.getException().getMessage());
        });
        CoreRequest.execute(task);
    }

    void dispose() {
        setObserving(false);
        logs.dispose();
    }
}
