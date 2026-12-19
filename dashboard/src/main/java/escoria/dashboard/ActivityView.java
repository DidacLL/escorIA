package escoria.dashboard;

import escoria.protocol.RunDTO;

import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;

/**
 * Activity destination: ordinary log console extended
 * with recorded Run information.
 */
public class ActivityView extends BorderPane {

    private final ListView<RunDTO> runs = new ListView<>();
    private final TextArea details = new TextArea();
    private final Label status = new Label();
    private final ComboBox<String> runSelection = new ComboBox<>();

    public ActivityView() {
        details.setEditable(false);

        runs.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(
                RunDTO run, boolean empty
            ) {
                super.updateItem(run, empty);

                setText(empty || run == null
                    ? null
                    : run.operationClass()
                        + "\n" + run.startedAt());
            }
        });

        runs.getSelectionModel()
            .selectedItemProperty()
            .addListener((observable, previous, selected) ->
                showRun(selected));

        runSelection.getItems().addAll(
            "Active Runs",
            "Recorded Runs"
        );

        runSelection.setValue("Active Runs");
        runSelection.setOnAction(event -> refresh());

        var refresh = new Button("Refresh");
        refresh.setOnAction(event -> refresh());

        var history = new BorderPane();
        history.setTop(new HBox(8, runSelection, refresh));
        history.setCenter(runs);

        var split = new SplitPane(history, details);
        split.setDividerPositions(0.35);

        setPadding(new Insets(8));
        var activity = new SplitPane(split, new LogView());
        activity.setOrientation(Orientation.VERTICAL);
        activity.setDividerPositions(0.6);

        setCenter(activity);
        setBottom(status);

        refresh();
    }

    private void showRun(RunDTO run) {
        if (run == null) {
            details.clear();
            return;
        }

        details.setText("""
            Run: %s
            Operation: %s
            Started: %s
            Finished: %s

            Input:
            %s

            Intermediate outputs:
            %s

            Output:
            %s

            Exception:
            %s

            Checkpoint:
            %s
            """.formatted(
                run.id(),
                run.operationClass(),
                run.startedAt(),
                run.finishedAt(),
                run.input(),
                run.intermediateOutputs(),
                run.output(),
                run.exception(),
                run.checkpoint()
            ));
    }

    private void refresh() {
        boolean active = "Active Runs".equals(
            runSelection.getValue()
        );

        var task = CoreRequest.create(client ->
            active ? client.getActiveRuns() : client.getRuns()
        );

        var selected = runs.getSelectionModel().getSelectedItem();

        setDisable(true);
        status.setText("Loading Runs...");

        task.setOnSucceeded(event -> {
            runs.getSelectionModel().clearSelection();
            runs.getItems().setAll(task.getValue());

            if (selected != null) {
                runs.getItems().stream()
                    .filter(run -> run.id().equals(selected.id()))
                    .findFirst()
                    .ifPresent(run ->
                        runs.getSelectionModel().select(run));
            }

            setDisable(false);
            status.setText("");
        });

        task.setOnFailed(event -> {
            setDisable(false);
            status.setText(task.getException().toString());
        });

        var thread = new Thread(task, "Run inspection");
        thread.setDaemon(true);
        thread.start();
    }

}
