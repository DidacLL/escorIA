package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.RunSummary;

import java.io.IOException;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

public class HomeView extends BorderPane {

    private final Label coreStatus = new Label("Core: Not checked");
    private final Label sessionActivity = new Label();
    private final ListView<RunSummary> recentRuns = new ListView<>();

    private boolean observing;
    private boolean loading;

    private final Timeline timer = new Timeline(
        new KeyFrame(Duration.seconds(1), event -> refresh())
    );

    public HomeView(
        Runnable openActivity,
        Runnable openConfiguration,
        Runnable openPlayground
    ) {
        var title = new Label("escorIA");
        title.setStyle("-fx-font-size: 28px;");

        var activity = new Button("Activity");
        activity.setOnAction(event -> openActivity.run());

        var configuration = new Button("Configuration");
        configuration.setOnAction(event -> openConfiguration.run());

        var playground = new Button("Playground");
        playground.setOnAction(event -> openPlayground.run());

        var documentation = new Button("Documentation");
        documentation.setOnAction(event -> {
            try {
                Documentation.open();
            } catch (IOException | UnsupportedOperationException failure) {
                var alert = new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.ERROR,
                    failure.getMessage()
                );
                alert.show();
            }
        });

        recentRuns.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(RunSummary run, boolean empty) {
                super.updateItem(run, empty);

                if (empty || run == null) {
                    setText(null);
                    return;
                }

                String state = run.failed() ? "Failed"
                    : run.finishedAt() != null ? "Completed"
                    : run.startedAt() == null ? "Queued"
                    : "Unfinished";

                setText(
                    run.operationClass()
                    + "\n" + state
                    + (run.startedAt() == null
                        ? ""
                        : " | " + run.startedAt())
                );
            }
        });

        recentRuns.setPlaceholder(
            new Label("No recent session activity.")
        );

        var shortcuts = new HBox(
            8, activity, configuration, playground, documentation
        );

        var overview = new VBox(
            12,
            title,
            coreStatus,
            sessionActivity,
            shortcuts,
            new Label("Recent activity"),
            recentRuns
        );

        VBox.setVgrow(recentRuns, Priority.ALWAYS);

        setPadding(new Insets(16));
        setCenter(overview);

        timer.setCycleCount(Timeline.INDEFINITE);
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
        if (!observing || loading) {
            return;
        }

        var task = CoreRequest.create(
            CoreClient::getSessionRunSummaries
        );

        loading = true;

        task.setOnSucceeded(event -> {
            loading = false;

            var runs = task.getValue();

            long unfinished = runs.stream()
                .filter(run -> run.finishedAt() == null)
                .count();

            coreStatus.setText("Core: Available");

            sessionActivity.setText(
                runs.size() + " session Runs"
                + " | " + unfinished + " unfinished"
            );

            var recent = runs.stream()
                .limit(10)
                .toList();

            if (!recent.equals(recentRuns.getItems())) {
                recentRuns.getItems().setAll(recent);
            }
        });

        task.setOnFailed(event -> {
            loading = false;

            // Keep the last known session state visible until the Core becomes reachable again.
            coreStatus.setText("Core: Not reachable");
        });

        var thread = new Thread(task, "Home overview");
        thread.setDaemon(true);
        thread.start();
    }
}
