package escoria.dashboard;

import escoria.protocol.RunSummary;
import escoria.protocol.RunDTO;
import escoria.protocol.CoreClient;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import tools.jackson.databind.JsonNode;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Region;
import javafx.util.Duration;

/** Continuous Run inspection alongside the Core log console. */
public class ActivityView extends BorderPane {

    private final TreeItem<RunSummary> root = new TreeItem<>();
    private final TreeView<RunSummary> runs = new TreeView<>(root);
    private final Map<String, TreeItem<RunSummary>> items = new HashMap<>();
    private final LogView logs = new LogView();
    private final RunLabels labels = new RunLabels();
    private final RunDetails details = new RunDetails(labels);
    private final Label status = new Label();
    private final ComboBox<String> runSelection = new ComboBox<>();
    private final Button compare = new Button("Compare");
    private final Consumer<UUID> openInComparison;

    private boolean loadingRuns;
    private boolean loadingDetails;
    private boolean loadingLabels;
    private boolean reloadRequested = true;
    private boolean observing;
    private RunSummary inspected;

    private final Timeline timer = new Timeline(
        new KeyFrame(Duration.millis(250), event -> refresh())
    );

    public ActivityView(Consumer<UUID> openInComparison, Consumer<RunDTO> reuseInput) {
        this.openInComparison = openInComparison;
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
                inspected = null;
                compare.setDisable(selected == null);
                details.clear();
                refreshDetails();
            });

        runSelection.getItems().addAll("Session Runs", "All Runs");
        runSelection.setValue("Session Runs");
        runSelection.setOnAction(event -> requestReload());

        var refresh = new Button("Refresh");
        refresh.setMinWidth(Region.USE_PREF_SIZE);
        refresh.setOnAction(event -> {
            refreshLabels();
            requestReload();
        });

        compare.setMinWidth(Region.USE_PREF_SIZE);
        compare.setDisable(true);
        compare.setOnAction(event -> {
            var selected = runs.getSelectionModel().getSelectedItem();
            if (selected != null && openInComparison != null) {
                openInComparison.accept(selected.getValue().id());
            }
        });

        var toolbar = new FlowPane(8, 4, runSelection, refresh, compare);
        toolbar.setPadding(new Insets(0, 0, 6, 0));

        var history = new BorderPane();
        history.setMinWidth(0);
        history.setMinHeight(0);
        history.setTop(toolbar);
        history.setCenter(runs);

        details.setMinWidth(0);
        details.setMinHeight(0);

        var split = new SplitPane(history, details);
        split.setDividerPositions(0.35);
        split.setMinHeight(0);
        var activity = new SplitPane(split, logs);
        activity.setOrientation(Orientation.VERTICAL);
        activity.setDividerPositions(0.6);

        setPadding(new Insets(8));
        setCenter(activity);
        setBottom(status);
        timer.setCycleCount(Timeline.INDEFINITE);
    }

    public void setOnReuseValue(Consumer<JsonNode> reuseValue) {
        details.setOnReuseValue(reuseValue);
    }

    public void setObserving(boolean observing) {
        this.observing = observing;
        logs.setObserving(observing);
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
        var task = CoreRequest.create(CoreClient::getOperations);
        task.setOnSucceeded(event -> {
            loadingLabels = false;
            labels.update(task.getValue());
            runs.refresh();
            inspected = null;
            refreshDetails();
        });
        task.setOnFailed(event -> loadingLabels = false);
        var thread = new Thread(task, "Run labels");
        thread.setDaemon(true);
        thread.start();
    }

    private void refresh() {
        if (!observing || loadingRuns) {
            return;
        }

        boolean replace = reloadRequested;
        reloadRequested = false;
        boolean history = replace && "All Runs".equals(runSelection.getValue());

        var task = CoreRequest.create(client -> history
            ? client.getRunSummaries() : client.getSessionRunSummaries());

        loadingRuns = true;
        task.setOnSucceeded(event -> {
            loadingRuns = false;
            if (!reloadRequested) {
                updateRuns(task.getValue(), replace);
                status.setText("");
                refreshDetails();
            }
            if (reloadRequested) {
                refresh();
            }
        });
        task.setOnFailed(event -> {
            loadingRuns = false;
            // Always resync on reconnect so dead-session Runs disappear after a Core restart.
            reloadRequested = true;
            status.setText(task.getException().toString());
        });

        var thread = new Thread(task, "Run observation");
        thread.setDaemon(true);
        thread.start();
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
        if (!observing || loadingDetails) {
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
        var task = CoreRequest.create(client -> client.getRun(id));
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
            status.setText(task.getException().toString());
        });
        var thread = new Thread(task, "Run details");
        thread.setDaemon(true);
        thread.start();
    }
}
