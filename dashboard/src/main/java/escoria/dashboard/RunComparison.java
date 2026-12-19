package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.RunSummary;

import java.time.Duration;

import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.SplitPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

public class RunComparison extends BorderPane {

    private final ComboBox<RunSummary> left = new ComboBox<>();
    private final ComboBox<RunSummary> right = new ComboBox<>();

    private final RunDetails leftDetails = new RunDetails();
    private final RunDetails rightDetails = new RunDetails();

    private final Label leftDuration = new Label();
    private final Label rightDuration = new Label();

    private final Label status = new Label();

    public RunComparison() {

        configureSelector(left);
        configureSelector(right);

        left.setOnAction(event ->
            inspect(left, leftDetails, leftDuration));

        right.setOnAction(event ->
            inspect(right, rightDetails, rightDuration));

        var refresh = new Button("Refresh Runs");
        refresh.setOnAction(event -> refresh());

        var leftPane = new VBox(
            8, left, leftDuration, leftDetails
        );

        var rightPane = new VBox(
            8, right, rightDuration, rightDetails
        );

        VBox.setVgrow(leftDetails, Priority.ALWAYS);
        VBox.setVgrow(rightDetails, Priority.ALWAYS);

        var split = new SplitPane(leftPane, rightPane);
        split.setDividerPositions(0.5);

        setTop(new HBox(8, refresh));
        setCenter(split);
        setBottom(status);
    }

    private void configureSelector(
        ComboBox<RunSummary> selector
    ) {
        selector.setPromptText("Select Run");
        selector.setMaxWidth(Double.MAX_VALUE);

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

                setText(empty || run == null
                    ? null
                    : run.operationClass()
                        + " | " + run.startedAt()
                        + " | " + run.id());
            }
        };
    }

    public void refresh() {

        var task = CoreRequest.create(
            CoreClient::getRunSummaries
        );

        setDisable(true);
        status.setText("Loading Runs...");

        task.setOnSucceeded(event -> {
            var runs = task.getValue();

            var leftId = left.getValue() == null
                ? null : left.getValue().id();

            var rightId = right.getValue() == null
                ? null : right.getValue().id();

            left.setOnAction(null);
            right.setOnAction(null);

            left.getItems().setAll(runs);
            right.getItems().setAll(runs);

            left.setValue(runs.stream()
                .filter(run -> run.id().equals(leftId))
                .findFirst()
                .orElse(null));

            right.setValue(runs.stream()
                .filter(run -> run.id().equals(rightId))
                .findFirst()
                .orElse(null));

            left.setOnAction(action ->
                inspect(left, leftDetails, leftDuration));

            right.setOnAction(action ->
                inspect(right, rightDetails, rightDuration));

            setDisable(false);
            status.setText("");

            inspect(left, leftDetails, leftDuration);
            inspect(right, rightDetails, rightDuration);
        });

        task.setOnFailed(event -> {
            setDisable(false);
            status.setText(task.getException().toString());
        });

        var thread = new Thread(task, "Comparison discovery");
        thread.setDaemon(true);
        thread.start();
    }

    private void inspect(
        ComboBox<RunSummary> selector,
        RunDetails details,
        Label duration
    ) {
        var selected = selector.getValue();

        details.clear();
        duration.setText("");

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
                details.setText("Run information not available.");
                return;
            }

            details.show(run);

            if (run.startedAt() != null
                    && run.finishedAt() != null) {

                var elapsed = Duration.between(
                    run.startedAt(),
                    run.finishedAt()
                );

                duration.setText(
                    "Duration: " + elapsed.toNanos() / 1_000_000.0
                        + " ms"
                );

            } else {
                duration.setText("Duration: Unfinished");
            }
        });

        task.setOnFailed(event -> {
            var current = selector.getValue();

            if (current != null && id.equals(current.id())) {
                details.setText(task.getException().toString());
            }
        });

        var thread = new Thread(task, "Comparison inspection");
        thread.setDaemon(true);
        thread.start();
    }
}
