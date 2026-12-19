package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.RunSummary;

import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

public class RunComparison extends BorderPane {

    private final ComboBox<RunSummary> left = new ComboBox<>();
    private final ComboBox<RunSummary> right = new ComboBox<>();

    private final RunDetails leftDetails = new RunDetails();
    private final RunDetails rightDetails = new RunDetails();

    private final Label status = new Label();

    public RunComparison() {

        configureSelector(left);
        configureSelector(right);

        left.setOnAction(event ->
            inspect(left, leftDetails));

        right.setOnAction(event ->
            inspect(right, rightDetails));

        var refresh = new Button("Refresh Runs");
        refresh.setOnAction(event -> refresh());

        var leftPane = new VBox(
            8, left, leftDetails
        );

        var rightPane = new VBox(
            8, right, rightDetails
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
                    : ClassNames.display(run.operationClass())
                        + " | " + run.startedAt()
                        + " | " + run.id());
                setTooltip(empty || run == null ? null
                    : new Tooltip(run.operationClass()));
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
                inspect(left, leftDetails));

            right.setOnAction(action ->
                inspect(right, rightDetails));

            setDisable(false);
            status.setText("");

            inspect(left, leftDetails);
            inspect(right, rightDetails);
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
        RunDetails details
    ) {
        var selected = selector.getValue();

        details.clear();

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
}
