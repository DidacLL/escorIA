package escoria.dashboard;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.CoreClient;
import escoria.protocol.RunSummary;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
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
    private final Button startCore = new Button("Start Core");
    private final Button restartCore = new Button("Restart Core");
    private final Button stopCore = new Button("Stop Core");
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

        startCore.setDisable(true);
        startCore.setOnAction(event -> launchCore());

        restartCore.setDisable(true);
        restartCore.setOnAction(event -> restartCore());

        stopCore.setDisable(true);
        stopCore.setOnAction(event -> stopCore(false));

        var statusRow = new HBox(8, coreStatus, startCore, restartCore, stopCore);
        statusRow.setAlignment(Pos.CENTER_LEFT);

        var shortcuts = new HBox(
            8, activity, configuration, playground, documentation
        );

        var overview = new VBox(
            12,
            title,
            statusRow,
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
            startCore.setDisable(true);
            restartCore.setDisable(false);
            stopCore.setDisable(false);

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
            startCore.setDisable(false);
            restartCore.setDisable(true);
            stopCore.setDisable(true);
        });

        var thread = new Thread(task, "Home overview");
        thread.setDaemon(true);
        thread.start();
    }

    private void restartCore() {
        stopCore(true);
    }

    private void stopCore(boolean relaunch) {
        startCore.setDisable(true);
        restartCore.setDisable(true);
        stopCore.setDisable(true);
        coreStatus.setText(relaunch ? "Core: Restarting..." : "Core: Stopping...");

        var task = CoreRequest.create(client -> {
            client.stopCore();
            return null;
        });

        task.setOnSucceeded(event -> {
            CoreRequest.close();
            if (relaunch) {
                waitAndLaunchCore();
            }
        });
        task.setOnFailed(event -> {
            CoreRequest.close();
            if (relaunch) {
                launchCore();
            } else {
                coreStatus.setText("Core: Not reachable");
                startCore.setDisable(false);
            }
        });

        var thread = new Thread(task, "Core stop");
        thread.setDaemon(true);
        thread.start();
    }

    private void waitAndLaunchCore() {
        Path launcher = findCoreLauncher();
        if (launcher == null) {
            coreStatus.setText("Core: Stopped (restart from IDE — no installed launcher)");
            startCore.setDisable(false);
            return;
        }

        // Wait briefly for the previous Core process to release port 8765 before launching a fresh one.
        var waiter = new Thread(() -> {
            long deadline = System.currentTimeMillis() + 5_000;
            while (System.currentTimeMillis() < deadline) {
                var probe = new CoreClient();
                try {
                    probe.connect();
                    probe.disconnect();
                    Thread.sleep(150);
                } catch (IOException closed) {
                    break;
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            javafx.application.Platform.runLater(this::launchCore);
        }, "Core restart");
        waiter.setDaemon(true);
        waiter.start();
    }

    private Path findCoreLauncher() {
        Path windowsLauncher = ApplicationPaths.ROOT.resolve("escorIA.exe");
        if (Files.isRegularFile(windowsLauncher)) {
            return windowsLauncher;
        }
        Path unixLauncher = ApplicationPaths.ROOT.resolve("bin").resolve("escorIA");
        return Files.isRegularFile(unixLauncher) ? unixLauncher : null;
    }

    private void launchCore() {
        Path launcher = findCoreLauncher();
        if (launcher == null) {
            coreStatus.setText("Core: Launcher not found in " + ApplicationPaths.ROOT);
            startCore.setDisable(false);
            return;
        }

        try {
            // Discard stdout/stderr so Core never blocks on unread Windows pipe buffers
            // (Core writes its own logs to logs/core-*.log).
            new ProcessBuilder(launcher.toString())
                .directory(ApplicationPaths.ROOT.toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
            coreStatus.setText("Core: Starting...");
            startCore.setDisable(true);
        } catch (IOException failure) {
            coreStatus.setText("Core: Failed to start (" + failure.getMessage() + ")");
            startCore.setDisable(false);
        }
    }
}
