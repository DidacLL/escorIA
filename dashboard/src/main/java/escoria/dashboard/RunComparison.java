package escoria.dashboard;

import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

public class RunComparison extends BorderPane {

    private record LoadedRuns(List<RunSummary> runs, List<OperationDTO> operations) {}

    private final List<RunSummary> allRuns = new ArrayList<>();
    private final ComboBox<String> operationFilter = new ComboBox<>();
    private final ComboBox<String> stateFilter = new ComboBox<>();
    private final TextField search = new TextField();
    private final Label matchCount = new Label();

    private final ComboBox<RunSummary> left = new ComboBox<>();
    private final ComboBox<RunSummary> right = new ComboBox<>();

    private final RunLabels labels = new RunLabels();
    private final RunDetails leftDetails = new RunDetails(labels);
    private final RunDetails rightDetails = new RunDetails(labels);

    private final Label status = new Label();
    private final Label inputs = new Label();
    private RunDTO leftRun;
    private RunDTO rightRun;
    private UUID pendingLeftId;
    private UUID pendingRightId;
    private boolean updatingSelectors;
    private boolean loadingRuns;

    public RunComparison(Consumer<RunDTO> reuseInput) {
        leftDetails.setOnReuseInput(reuseInput);
        rightDetails.setOnReuseInput(reuseInput);

        operationFilter.setPromptText("All Operations");
        operationFilter.setCellFactory(view -> operationFilterCell());
        operationFilter.setButtonCell(operationFilterCell());
        operationFilter.setOnAction(event -> applyFilter());

        var clearOperation = new Button("All");
        clearOperation.setMinWidth(Region.USE_PREF_SIZE);
        clearOperation.setOnAction(event -> operationFilter.setValue(null));

        stateFilter.getItems().addAll("All states", "Completed", "Failed", "Unfinished");
        stateFilter.setValue("All states");
        stateFilter.setOnAction(event -> applyFilter());

        search.setPromptText("Filter by ID, Operation, caller, time");
        search.textProperty().addListener((o, previous, value) -> applyFilter());

        configureSelector(left);
        configureSelector(right);

        left.setOnAction(event -> {
            if (!updatingSelectors) {
                inspect(left, leftDetails);
            }
        });

        right.setOnAction(event -> {
            if (!updatingSelectors) {
                inspect(right, rightDetails);
            }
        });

        var refresh = new Button("Refresh Runs");
        refresh.setMinWidth(Region.USE_PREF_SIZE);
        refresh.setOnAction(event -> refresh());

        var controls = new FlowPane(
            8, 6, refresh, operationFilter, clearOperation, stateFilter, search, matchCount
        );
        controls.setAlignment(Pos.CENTER_LEFT);
        controls.setPadding(new Insets(0, 0, 8, 0));

        leftDetails.setMinWidth(0);
        leftDetails.setMinHeight(0);
        rightDetails.setMinWidth(0);
        rightDetails.setMinHeight(0);

        var leftPane = new VBox(
            8, left, leftDetails
        );
        leftPane.setMinWidth(0);
        leftPane.setMinHeight(0);

        var rightPane = new VBox(
            8, right, rightDetails
        );
        rightPane.setMinWidth(0);
        rightPane.setMinHeight(0);

        VBox.setVgrow(leftDetails, Priority.ALWAYS);
        VBox.setVgrow(rightDetails, Priority.ALWAYS);

        var split = new SplitPane(leftPane, rightPane);
        split.setDividerPositions(0.5);

        setPadding(new Insets(8));
        inputs.setWrapText(true);
        inputs.managedProperty().bind(inputs.textProperty().isNotEmpty());
        setTop(new VBox(4, controls, inputs));
        setCenter(split);
        setBottom(status);
    }

    /** Brings a specific Run into Comparison (left slot, or right slot if left is already filled). */
    public void openRun(UUID runId) {
        if (runId == null) {
            return;
        }
        var currentLeft = left.getValue() == null ? pendingLeftId : left.getValue().id();
        var currentRight = right.getValue() == null ? pendingRightId : right.getValue().id();
        if (runId.equals(currentLeft) || runId.equals(currentRight)) {
            refresh();
            return;
        }
        if (currentLeft != null && currentRight == null) {
            pendingRightId = runId;
        } else {
            pendingLeftId = runId;
        }
        refresh();
    }

    private ListCell<String> operationFilterCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : labels.title(item));
                setTooltip(empty || item == null ? null : new Tooltip(item));
            }
        };
    }

    private void configureSelector(
        ComboBox<RunSummary> selector
    ) {
        selector.setPromptText("Select Run");
        selector.setMaxWidth(Double.MAX_VALUE);
        selector.setMinWidth(0);

        selector.setCellFactory(view -> runCell());
        selector.setButtonCell(runCell());
    }

    private ListCell<RunSummary> runCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(
                RunSummary run, boolean empty
            ) {
                super.updateItem(run, empty);

                if (empty || run == null) {
                    setText(null);
                    setTooltip(null);
                    return;
                }
                String state = RunLabels.state(run);
                String shortId = run.id().toString().substring(0, 8);
                setText(
                    labels.title(run.operationClass())
                        + " | " + state
                        + (run.startedAt() == null ? "" : " | " + RunLabels.time(run.startedAt()))
                        + " | " + shortId
                );
                setTooltip(new Tooltip(
                    run.operationClass()
                        + "\nRun: " + run.id()
                        + (run.callerId() == null ? "" : "\nCalled by: " + run.callerId())
                ));
            }
        };
    }

    private void applyFilter() {
        var selectedOperation = operationFilter.getValue();
        var selectedState = stateFilter.getValue();
        var query = search.getText() == null ? "" : search.getText().strip().toLowerCase(Locale.ROOT);

        var filtered = allRuns.stream()
            .filter(run -> selectedOperation == null
                || selectedOperation.equals(run.operationClass()))
            .filter(run -> "All states".equals(selectedState)
                || selectedState == null
                || ("Unfinished".equals(selectedState)
                    ? (!run.failed() && run.finishedAt() == null)
                    : selectedState.equals(RunLabels.state(run))))
            .filter(run -> query.isEmpty()
                || run.id().toString().toLowerCase(Locale.ROOT).contains(query)
                || run.operationClass().toLowerCase(Locale.ROOT).contains(query)
                || labels.title(run.operationClass()).toLowerCase(Locale.ROOT).contains(query)
                || (run.callerId() != null && run.callerId().toLowerCase(Locale.ROOT).contains(query))
                || (run.startedAt() != null
                    && (RunLabels.time(run.startedAt()).contains(query)
                        || run.startedAt().toString().toLowerCase(Locale.ROOT).contains(query))))
            .toList();

        matchCount.setText(filtered.size() + " / " + allRuns.size() + " Runs");

        var currentLeft = left.getValue();
        var currentRight = right.getValue();
        updatingSelectors = true;
        try {
            left.getItems().setAll(filtered);
            right.getItems().setAll(filtered);
            left.setValue(currentLeft);
            right.setValue(currentRight);
        } finally {
            updatingSelectors = false;
        }
    }

    public void refresh() {
        if (loadingRuns) return;
        loadingRuns = true;
        var task = CoreRequest.create(client -> new LoadedRuns(client.getRunSummaries(), client.getOperations()));

        setDisable(true);
        status.setText("Loading Runs...");

        task.setOnSucceeded(event -> {
            loadingRuns = false;
            var runs = task.getValue().runs();
            labels.update(task.getValue().operations());
            allRuns.clear();
            allRuns.addAll(runs);

            var selectedOperation = operationFilter.getValue();
            var operations = runs.stream()
                .map(RunSummary::operationClass)
                .distinct()
                .sorted()
                .toList();

            var targetLeftId = pendingLeftId != null
                ? pendingLeftId
                : (left.getValue() == null ? null : left.getValue().id());
            var targetRightId = pendingRightId != null
                ? pendingRightId
                : (right.getValue() == null ? null : right.getValue().id());
            pendingLeftId = null;
            pendingRightId = null;

            updatingSelectors = true;
            try {
                operationFilter.setOnAction(null);
                operationFilter.getItems().setAll(operations);
                operationFilter.setValue(
                    operations.contains(selectedOperation) ? selectedOperation : null
                );
                operationFilter.setOnAction(action -> applyFilter());

                left.setValue(runs.stream()
                    .filter(run -> run.id().equals(targetLeftId))
                    .findFirst()
                    .orElse(null));

                right.setValue(runs.stream()
                    .filter(run -> run.id().equals(targetRightId))
                    .findFirst()
                    .orElse(null));
            } finally {
                updatingSelectors = false;
            }

            applyFilter();

            setDisable(false);
            status.setText("");

            inspect(left, leftDetails);
            inspect(right, rightDetails);
        });

        task.setOnFailed(event -> {
            loadingRuns = false;
            setDisable(false);
            status.setText(task.getException().toString());
        });

        var thread = new Thread(task, "Comparison discovery");
        thread.setDaemon(true);
        thread.start();
    }

    private void inspect(
        ComboBox<RunSummary> selector,
        RunDetails details
    ) {
        var selected = selector.getValue();

        details.clear();
        compared(details, null);

        if (selected == null) {
            return;
        }

        var id = selected.id();

        var task = CoreRequest.create(
            client -> client.getRun(id)
        );

        task.setOnSucceeded(event -> {
            var current = selector.getValue();

            if (current == null || !id.equals(current.id())) {
                return;
            }

            var run = task.getValue();

            if (run == null) {
                details.showMessage("Run information not available.");
                return;
            }

            details.show(run);
            compared(details, run);

        });

        task.setOnFailed(event -> {
            var current = selector.getValue();

            if (current != null && id.equals(current.id())) {
                details.showMessage(task.getException().toString());
            }
        });

        var thread = new Thread(task, "Comparison inspection");
        thread.setDaemon(true);
        thread.start();
    }

    private void compared(RunDetails details, RunDTO run) {
        if (details == leftDetails) {
            leftRun = run;
        } else {
            rightRun = run;
        }
        if (leftRun == null || rightRun == null) {
            inputs.setText("");
        } else if (leftRun.input() == null && rightRun.input() == null) {
            inputs.setText("Neither Run has a recorded input.");
        } else {
            inputs.setText(Objects.equals(leftRun.input(), rightRun.input())
                ? "The recorded inputs match."
                : "The recorded inputs differ.");
        }
    }
}
