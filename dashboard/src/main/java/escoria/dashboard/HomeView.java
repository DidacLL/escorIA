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
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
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
    private boolean transitioning;
    private boolean shutdownUnconfirmed;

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
                    setTooltip(null);
                    return;
                }

                String state = run.failed() ? "Failed"
                    : run.finishedAt() != null ? "Completed"
                    : run.startedAt() == null ? "Queued"
                    : "Unfinished";

                setText(
                    ClassNames.display(run.operationClass())
                    + "\n" + state
                    + (run.startedAt() == null
                        ? ""
                        : " | " + run.startedAt())
                );
                setTooltip(new Tooltip(run.operationClass()));
            }
        });

        recentRuns.setPlaceholder(
            new Label("No recent session activity.")
        );

        coreStatus.setWrapText(true);
        startCore.setMinWidth(Region.USE_PREF_SIZE);
        restartCore.setMinWidth(Region.USE_PREF_SIZE);
        stopCore.setMinWidth(Region.USE_PREF_SIZE);

        startCore.setDisable(true);
        startCore.setOnAction(event -> launchCore());

        restartCore.setDisable(true);
        restartCore.setOnAction(event -> restartCore());

        stopCore.setDisable(true);
        stopCore.setOnAction(event -> stopCore(false));

        var statusRow = new FlowPane(8, 6, coreStatus, startCore, restartCore, stopCore);
        statusRow.setAlignment(Pos.CENTER_LEFT);

        activity.setMinWidth(Region.USE_PREF_SIZE);
        configuration.setMinWidth(Region.USE_PREF_SIZE);
        playground.setMinWidth(Region.USE_PREF_SIZE);
        documentation.setMinWidth(Region.USE_PREF_SIZE);

        var shortcuts = new FlowPane(
            8, 6, activity, configuration, playground, documentation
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
        if (!observing || loading || transitioning) {
            return;
        }

        var task = CoreRequest.create(
            CoreClient::getSessionRunSummaries
        );

        loading = true;

        task.setOnSucceeded(event -> {
            loading = false;

            if (transitioning) {
                return;
            }
            shutdownUnconfirmed = false;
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

            if (transitioning || shutdownUnconfirmed) {
                return;
            }

            // Keep the last known session state visible until the Core becomes reachable again.
            coreStatus.setText("Core: Not reachable");
            startCore.setDisable(false);
            restartCore.setDisable(true);
            stopCore.setDisable(true);
        });

        CoreRequest.execute(task);
    }

    private void restartCore() {
        stopCore(true);
    }

    private void stopCore(boolean relaunch) {
        if (transitioning) {
            return;
        }
        transitioning = true;
        startCore.setDisable(true);
        restartCore.setDisable(true);
        stopCore.setDisable(true);
        coreStatus.setText(relaunch ? "Core: Restarting..." : "Core: Stopping...");

        var stopAttempted = new java.util.concurrent.atomic.AtomicBoolean();
        var task = new javafx.concurrent.Task<Void>() {
            @Override
            protected Void call() throws Exception {
                var client = new CoreClient();
                long pid;
                try {
                    client.connect();
                    stopAttempted.set(true);
                    pid = client.stopCore();
                } finally {
                    client.disconnect();
                }
                if (pid <= 0) {
                    throw new IOException("Core did not return its process identity");
                }
                // A closed listener is not completion. Wait for the actual process,
                // including its Run completion, database drain and shutdown hooks.
                var process = ProcessHandle.of(pid);
                if (process.isPresent()) {
                    process.get().onExit().get();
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
                coreStatus.setText("Core: Stopped");
                startCore.setDisable(false);
            }
        });
        task.setOnFailed(event -> {
            CoreRequest.close();
            transitioning = false;
            if (stopAttempted.get()) {
                shutdownUnconfirmed = true;
                coreStatus.setText("Core: Shutdown not confirmed (" + task.getException().getMessage() + ")");
                // A failed request after sending stop is not permission to start a replacement.
                startCore.setDisable(true);
            } else {
                shutdownUnconfirmed = false;
                coreStatus.setText("Core: Not reachable");
                startCore.setDisable(false);
            }
            refresh();
        });

        var thread = new Thread(task, "Core shutdown");
        thread.setDaemon(true);
        thread.start();
    }

    private Path findCoreLauncher() {
        Path windowsCore = ApplicationPaths.ROOT.resolve("escorIA-core.exe");
        if (Files.isRegularFile(windowsCore)) {
            return windowsCore;
        }
        Path unixCore = ApplicationPaths.ROOT.resolve("bin").resolve("escorIA-core");
        if (Files.isRegularFile(unixCore)) {
            return unixCore;
        }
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
