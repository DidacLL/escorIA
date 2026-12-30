package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.SystemResources;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.stage.FileChooser;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;
import javafx.util.StringConverter;

import static escoria.dashboard.ResourceSetupBackend.Action;
import static escoria.dashboard.ResourceSetupBackend.CapabilityOptions;
import static escoria.dashboard.ResourceSetupBackend.Outcome;
import static escoria.dashboard.ResourceSetupBackend.Recommendation;
import static escoria.dashboard.ResourceSetupBackend.Selection;

/** Owner-selected, non-modal provisioning of local computational resources. */
final class ResourceSetupWindow {
    private static final Logger LOG = Logger.getLogger(ResourceSetupWindow.class.getName());
    static final String COMPLETED_KEY = "resourceSetup.completed";

    private final Path root;
    private final ResourceSetupBackend backend;
    private final AccelerationSetup accelerationSetup;
    private final Stage stage = new Stage();
    private final Runnable configurationChanged;
    private final Runnable restartCore;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(action -> {
        var thread = new Thread(action, "dashboard-resource-setup");
        thread.setDaemon(true);
        return thread;
    });

    private final Label hardware = new Label();
    private final Label status = new Label();
    private final ProgressBar progress = new ProgressBar();
    private final VBox choices = new VBox(10);
    private final VBox acceleration = new VBox(7);
    private final ComboBox<Acceleration> accelerator = new ComboBox<>();
    private final TextField gpuDirectory = new TextField();
    private final Label gpuStatus = new Label();
    private final HBox gpuLocal = new HBox(6);
    private final Button restart = new Button("Restart escorIA to apply runtime settings");
    private final VBox optional = new VBox(8);
    private final Button start = new Button("Start setup");
    private final Button skip = new Button("Skip setup");
    private final Button reload = new Button("Reload catalogs");
    private final Button retry = new Button("Retry recommendations");
    private final Button cancel = new Button("Cancel setup");
    private final Button done = new Button("Close");
    private final List<CapabilityRow> rows = new ArrayList<>();
    private final List<Runnable> closeCallbacks = new ArrayList<>();
    private final ResourceFileTransfer.Cancellation cancellation = new ResourceFileTransfer.Cancellation();
    private final Timeline closing = new Timeline(new KeyFrame(Duration.millis(100), event -> checkClose()));

    private final PauseTransition gpuRetry = new PauseTransition(Duration.millis(500));
    private long gpuObservationDeadline;
    private Task<?> loadingTask;
    private long loadGeneration;
    private boolean provisioning;
    private boolean recordingDecision;
    private boolean loaded;
    private boolean restartRequired;

    private enum Acceleration {
        KEEP("Keep current settings"), CPU("Use built-in CPU runtime"), INSTALL("Install GPU acceleration"), REUSE("Use existing GPU runtime");
        private final String label;
        Acceleration(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    private record SetupChoices(List<CapabilityOptions> capabilities, boolean recommended, boolean installAvailable,
                                long downloadBytes, Optional<Path> configured, Optional<Path> detected, String gpuError) {}
    private LlamaCppSetupPane llamaPane;

    ResourceSetupWindow(Stage owner, Path root, Runnable configurationChanged) {
        this(owner, root, configurationChanged, null, AccelerationSetup.platformDefault(root));
    }

    ResourceSetupWindow(Stage owner, Path root, Runnable configurationChanged, Runnable restartCore) {
        this(owner, root, configurationChanged, restartCore, AccelerationSetup.platformDefault(root));
    }

    ResourceSetupWindow(Stage owner, Path root, Runnable configurationChanged, Runnable restartCore,
                        AccelerationSetup accelerationSetup) {
        this.root = root.toAbsolutePath().normalize();
        this.backend = new ResourceSetupBackend(this.root);
        this.accelerationSetup = accelerationSetup == null ? AccelerationSetup.platformDefault(this.root) : accelerationSetup;
        this.configurationChanged = configurationChanged;
        this.restartCore = restartCore;
        stage.initOwner(owner);
        stage.setTitle("escorIA — Local resource setup");

        var title = new Label("Set up local resources");
        title.getStyleClass().add("dashboard-heading");
        var description = new Label("Install recommended resources, choose alternatives, reuse existing files, or skip any capability.");
        description.setWrapText(true);
        hardware.getStyleClass().add("dashboard-muted");
        hardware.setWrapText(true);
        var header = new VBox(6, title, description, hardware);
        header.setPadding(new Insets(16, 16, 8, 16));

        optional.setId("resource-setup-optional");
        var gpuHeading = new Label("Computational acceleration");
        gpuHeading.getStyleClass().add("dashboard-section-title");
        gpuStatus.setWrapText(true);
        gpuDirectory.setPromptText("Existing compatible native runtime directory");
        gpuDirectory.setEditable(false);
        HBox.setHgrow(gpuDirectory, Priority.ALWAYS);
        var browseGpu = new Button("Browse…");
        browseGpu.setOnAction(event -> {
            Path selected = InputMediaSupport.chooseDirectory(gpuDirectory, "Select compatible GPU runtime directory");
            if (selected != null) gpuDirectory.setText(selected.toAbsolutePath().toString());
        });
        gpuLocal.getChildren().setAll(gpuDirectory, browseGpu);
        gpuLocal.managedProperty().bind(gpuLocal.visibleProperty());
        gpuLocal.visibleProperty().bind(accelerator.valueProperty().isEqualTo(Acceleration.REUSE));
        accelerator.setMaxWidth(Double.MAX_VALUE);
        acceleration.getStyleClass().add("dashboard-card");
        acceleration.getChildren().setAll(gpuHeading, accelerator, gpuStatus, gpuLocal);
        acceleration.setVisible(false);
        acceleration.managedProperty().bind(acceleration.visibleProperty());
        var content = new VBox(12, acceleration, choices, optional);
        content.setPadding(new Insets(8, 16, 12, 16));
        var scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);

        start.setId("resource-setup-start");
        skip.setId("resource-setup-skip");
        cancel.setId("resource-setup-cancel");
        status.setId("resource-setup-status");
        start.getStyleClass().add("primary-action");
        start.setOnAction(event -> provision());
        skip.setOnAction(event -> recordSkip());
        reload.setOnAction(event -> load(null));
        retry.setOnAction(event -> load(null));
        cancel.setOnAction(event -> requestCancellation());
        done.setOnAction(event -> closeWhenIdle(null));
        restart.setVisible(false);
        restart.managedProperty().bind(restart.visibleProperty());
        restart.setOnAction(event -> {
            if (busy()) {
                status.setText("Finish or cancel the current setup action before restarting.");
                return;
            }
            restartRequired = false;
            closeWhenIdle(restartCore);
        });
        var buttons = new FlowPane(8, 6, start, skip, reload, retry, cancel, restart, done);
        status.setWrapText(true);
        progress.setMaxWidth(Double.MAX_VALUE);
        showProgress(false);
        var footer = new VBox(8, status, progress, buttons);
        footer.setPadding(new Insets(8, 16, 16, 16));
        var pane = new BorderPane(scroll, header, null, footer, null);
        var scene = new Scene(pane, 850, 710);
        var css = Dashboard.class.getResource("dashboard.css");
        if (css != null) scene.getStylesheets().add(css.toExternalForm());
        stage.setScene(scene);
        stage.setMinWidth(650);
        stage.setMinHeight(450);
        stage.setOnCloseRequest(event -> {
            event.consume();
            closeWhenIdle(null);
        });
        closing.setCycleCount(Timeline.INDEFINITE);
        updateControls();
    }

    /** The setup marker is owner-editable under the same root as other Dashboard settings. */
    static boolean completed(Path root) {
        Path settings = dashboardSettings(root);
        try {
            return Files.isRegularFile(settings)
                && Boolean.parseBoolean(ConfigFileStore.readProperties(settings).get(COMPLETED_KEY));
        } catch (IOException failure) {
            LOG.log(Level.WARNING, "Could not read the resource setup preference", failure);
            return false;
        }
    }

    static void rememberDecision(Path root) throws IOException {
        Path file = dashboardSettings(root);
        KeyBindings.ensureTemplate(file);
        ConfigFileStore.writePropertyEntries(file, List.of(new ConfigFileStore.PropertyEntry(
            COMPLETED_KEY, "true", "", "", true)), "escorIA Dashboard settings");
    }

    private static Path dashboardSettings(Path root) {
        return root.resolve("configuration").resolve("dashboard.properties");
    }

    void show(SystemResources snapshot) {
        if (stage.isShowing()) {
            stage.toFront();
            stage.requestFocus();
            return;
        }
        stage.show();
        stage.toFront();
        if (!busy()) load(snapshot);
    }

    /** Loads recommendations only. Provisioning is performed exclusively by Start setup. */
    private void load(SystemResources snapshot) {
        if (busy() || loadingTask != null) return;
        long generation = ++loadGeneration;
        gpuRetry.stop();
        gpuObservationDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        loaded = false;
        acceleration.setVisible(false);
        rows.clear();
        choices.getChildren().clear();
        optional.getChildren().clear();
        llamaPane = null;
        done.setText("Close");
        skip.setText("Skip setup");
        cancellation.reset();
        status.setText("Reading Core's hardware observations…");
        hardware.setText("");
        showProgress(false);
        if (snapshot != null) {
            loadRecommendations(snapshot, generation);
            return;
        }
        requestSnapshot(generation);
    }

    private void requestSnapshot(long generation) {
        var task = CoreRequest.createInspection(CoreClient::getSystemResources);
        loadingTask = task;
        updateControls();
        task.setOnSucceeded(event -> {
            if (generation != loadGeneration) return;
            loadingTask = null;
            if (task.getValue() == null) {
                status.setText("Core did not provide hardware observations. Retry when Core is ready.");
                updateControls();
            } else loadRecommendations(task.getValue(), generation);
        });
        task.setOnFailed(event -> {
            if (generation != loadGeneration) return;
            loadingTask = null;
            status.setText("Could not read hardware observations. Start Core if needed, then retry. "
                + message(task.getException()));
            updateControls();
        });
        CoreRequest.execute(task);
    }

    private void loadRecommendations(SystemResources snapshot, long generation) {
        hardware.setText(formatHardware(snapshot));
        if (!snapshot.gpuObservationComplete() && snapshot.gpus().isEmpty()
                && System.nanoTime() < gpuObservationDeadline) {
            status.setText("Detecting available graphics hardware…");
            gpuRetry.setOnFinished(event -> {
                if (generation == loadGeneration) requestSnapshot(generation);
            });
            gpuRetry.playFromStart();
            updateControls();
            return;
        }
        status.setText("Reading local resource choices…");
        llamaPane = new LlamaCppSetupPane(root, snapshot, configurationChanged, this::updateControls);
        var optionalHeading = new Label("Optional language model");
        optionalHeading.getStyleClass().add("dashboard-section-title");
        optional.getChildren().setAll(optionalHeading, llamaPane);
        var task = new Task<SetupChoices>() {
            @Override protected SetupChoices call() throws IOException {
                Optional<AccelerationSetup.ManagedDownload> download = Optional.empty();
                Optional<Path> configured = Optional.empty();
                Optional<Path> detected = Optional.empty();
                String gpuError = "";
                try {
                    configured = accelerationSetup.configuredDirectory();
                    detected = accelerationSetup.detectDirectory();
                    download = accelerationSetup.managedDownload(snapshot);
                } catch (IOException failure) {
                    gpuError = message(failure);
                }
                boolean recommended = download.map(AccelerationSetup.ManagedDownload::recommended).orElse(false);
                return new SetupChoices(backend.options(snapshot, recommended || configured.isPresent()),
                    recommended, download.isPresent(), download.map(AccelerationSetup.ManagedDownload::bytes).orElse(0L),
                    configured, detected, gpuError);
            }
        };
        loadingTask = task;
        updateControls();
        task.setOnSucceeded(event -> {
            if (generation != loadGeneration) return;
            loadingTask = null;
            SetupChoices setupChoices = task.getValue();
            configureAcceleration(setupChoices);
            for (CapabilityOptions options : setupChoices.capabilities()) {
                var row = new CapabilityRow(options);
                rows.add(row);
                choices.getChildren().add(row.card);
            }
            loaded = true;
            status.setText("Review the choices and select Start setup when ready. Recommendations are editable in Configuration ("
                + ResourceSetupBackend.CATALOG_FILE + ").");
            configurationChanged.run();
            updateControls();
        });
        task.setOnFailed(event -> {
            if (generation != loadGeneration) return;
            loadingTask = null;
            status.setText("Could not read resource recommendations. " + message(task.getException()));
            updateControls();
        });
        worker.execute(task);
    }

    private void configureAcceleration(SetupChoices setup) {
        accelerator.getItems().setAll(Acceleration.KEEP, Acceleration.CPU);
        if (setup.installAvailable()) accelerator.getItems().add(Acceleration.INSTALL);
        accelerator.getItems().add(Acceleration.REUSE);
        gpuDirectory.setText(setup.detected().map(Path::toString).orElse(""));
        if (setup.configured().isPresent()) {
            accelerator.setValue(Acceleration.KEEP);
            gpuStatus.setText("Configured GPU runtime: " + setup.configured().get());
        } else if (setup.recommended()) {
            accelerator.setValue(setup.detected().isPresent() ? Acceleration.REUSE : Acceleration.INSTALL);
            gpuStatus.setText("Compatible graphics hardware detected. The managed GPU runtime download is "
                + formatBytes(setup.downloadBytes()) + ". The runtime is checked on this computer before activation.");
        } else {
            accelerator.setValue(Acceleration.KEEP);
            gpuStatus.setText(setup.installAvailable()
                ? "CPU runtime included. GPU compatibility could not be established automatically. You can install or select an existing compatible runtime explicitly."
                : "CPU runtime included. Managed GPU download is not available for this hardware or operating system, or you can select an existing compatible runtime directory.");
        }
        if (!setup.gpuError().isBlank()) gpuStatus.setText(gpuStatus.getText() + " " + setup.gpuError());
        acceleration.setVisible(true);
    }

    private void provision() {
        if (!loaded || provisioning || recordingDecision || loadingTask != null) return;
        if (llamaPane != null && llamaPane.busy()) {
            status.setText("Finish or cancel the current optional llama.cpp action before starting.");
            return;
        }
        final List<Selection> selections;
        final Acceleration selectedAcceleration = accelerator.getValue();
        final Path selectedDirectory;
        try {
            selections = rows.stream().map(CapabilityRow::selection).toList();
            if (selectedAcceleration == Acceleration.REUSE && gpuDirectory.getText().isBlank()) {
                throw new IllegalArgumentException("Select an existing GPU runtime directory.");
            }
            selectedDirectory = selectedAcceleration == Acceleration.REUSE ? Path.of(gpuDirectory.getText()) : null;
        } catch (IllegalArgumentException invalid) {
            status.setText(invalid.getMessage());
            return;
        }
        cancellation.reset();
        provisioning = true;
        status.setText("Preparing selected resources…");
        showProgress(true);
        progress.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        updateControls();

        record ProvisionResult(List<Outcome> outcomes, boolean remembered, String markerError, Path gpuDirectory, boolean cpuSelected, String gpuError) {}
        var task = new Task<ProvisionResult>() {
            @Override protected ProvisionResult call() throws Exception {
                Path gpuDirectory = null;
                boolean cpuSelected = false;
                String gpuError = "";
                try {
                    if (selectedAcceleration == Acceleration.INSTALL) {
                        gpuDirectory = accelerationSetup.installManaged(this::updateMessage, cancellation);
                    } else if (selectedAcceleration == Acceleration.REUSE) {
                        updateMessage("Checking existing GPU acceleration…");
                        gpuDirectory = accelerationSetup.useDirectory(selectedDirectory, cancellation);
                    } else if (selectedAcceleration == Acceleration.CPU) {
                        cpuSelected = accelerationSetup.useCpu(cancellation);
                    }
                } catch (java.util.concurrent.CancellationException cancelled) {
                    return new ProvisionResult(List.of(), false, "", null, false, "");
                } catch (IOException | RuntimeException failure) {
                    gpuError = message(failure);
                }
                if (cancellation.getAsBoolean()) {
                    return new ProvisionResult(List.of(), false, "", gpuDirectory, cpuSelected, gpuError);
                }
                List<Outcome> outcomes = backend.provision(selections, item -> {
                    if (cancellation.getAsBoolean()) return;
                    String detail = item.capability().title() + " · " + item.message();
                    if (item.totalBytes() > 0) {
                        updateProgress(item.completedBytes(), item.totalBytes());
                        detail += " (" + formatBytes(item.completedBytes()) + " / "
                            + formatBytes(item.totalBytes()) + ")";
                    } else updateProgress(-1, -1);
                    updateMessage(detail);
                }, cancellation);
                boolean successful = !cancellation.getAsBoolean() && gpuError.isEmpty() && outcomes.size() == selections.size()
                    && outcomes.stream().allMatch(Outcome::success);
                if (successful) {
                    try {
                        rememberDecision(root);
                    } catch (IOException failure) {
                        LOG.log(Level.WARNING, "Could not save resource setup preference", failure);
                        return new ProvisionResult(outcomes, false, message(failure), gpuDirectory, cpuSelected, gpuError);
                    }
                }
                return new ProvisionResult(outcomes, successful, "", gpuDirectory, cpuSelected, gpuError);
            }
        };
        progress.progressProperty().bind(task.progressProperty());
        task.messageProperty().addListener((o, previous, next) -> {
            if (!cancellation.getAsBoolean() && next != null && !next.isBlank()) status.setText(next);
        });
        task.setOnSucceeded(event -> {
            provisioning = false;
            progress.progressProperty().unbind();
            showProgress(false);
            ProvisionResult result = task.getValue();
            if (result.gpuDirectory() != null) {
                gpuDirectory.setText(result.gpuDirectory().toString());
                accelerator.setValue(Acceleration.KEEP);
                gpuStatus.setText("GPU acceleration configured. Restart escorIA to activate it.");
                restartRequired = true;
            } else if (result.cpuSelected()) {
                accelerator.setValue(Acceleration.KEEP);
                gpuStatus.setText("Built-in CPU runtime selected. Restart escorIA to activate the change.");
                restartRequired = true;
            } else if (!result.gpuError().isEmpty()) {
                gpuStatus.setText("GPU setup needs attention: " + result.gpuError());
            }
            for (Outcome outcome : result.outcomes()) {
                for (CapabilityRow row : rows) {
                    if (row.options.capability() == outcome.capability()) row.present(outcome);
                }
            }
            if (result.remembered()) {
                status.setText(restartRequired ? "Selected resources are ready. Restart escorIA to apply the runtime settings."
                    : "Selected resources are ready. You can reopen this setup from Configuration.");
                done.setText("Done");
                skip.setText("Skip remaining choices");
            } else if (!result.markerError().isEmpty()) {
                status.setText("Resources configured, but setup completion could not be remembered. "
                    + result.markerError());
            } else if (cancellation.getAsBoolean()) {
                status.setText("Setup cancelled. Completed choices were kept. Retry or skip the remaining choices.");
            } else {
                status.setText("Some choices need attention. Correct or skip them, then try Start setup again.");
            }
            configurationChanged.run();
            updateControls();
        });
        task.setOnFailed(event -> {
            provisioning = false;
            progress.progressProperty().unbind();
            showProgress(false);
            status.setText("Setup could not finish. " + message(task.getException()));
            configurationChanged.run();
            updateControls();
        });
        worker.execute(task);
    }

    /** Skipping records an explicit decision without changing any model paths. */
    private void recordSkip() {
        if (busy() || loadingTask != null) {
            status.setText("Wait for the current setup action to finish or cancel it first.");
            return;
        }
        recordingDecision = true;
        status.setText("Saving your setup preference…");
        updateControls();
        var task = new Task<Void>() {
            @Override protected Void call() throws IOException {
                rememberDecision(root);
                return null;
            }
        };
        task.setOnSucceeded(event -> {
            recordingDecision = false;
            status.setText("Setup skipped. You can reopen it from Configuration.");
            updateControls();
            closeWhenIdle(null);
        });
        task.setOnFailed(event -> {
            recordingDecision = false;
            status.setText("Could not save setup preference. " + message(task.getException()));
            updateControls();
        });
        worker.execute(task);
    }

    boolean busy() {
        return provisioning || recordingDecision || (llamaPane != null && llamaPane.busy());
    }

    private void requestCancellation() {
        if (provisioning && cancellation.cancel()) {
            status.setText("Cancelling setup; completed choices will be kept…");
            accelerationSetup.cancelProcess();
            updateControls();
        }
        if (llamaPane != null && llamaPane.busy()) llamaPane.cancel();
    }

    /** A normal close or application exit waits for cooperative cancellation and cleanup. */
    void closeWhenIdle(Runnable callback) {
        if (callback != null) closeCallbacks.add(callback);
        ++loadGeneration;
        gpuRetry.stop();
        if (loadingTask != null) {
            loadingTask.cancel();
            loadingTask = null;
            updateControls();
        }
        if (busy()) {
            requestCancellation();
            if (!stage.isShowing()) stage.show();
            stage.toFront();
            closing.play();
        } else checkClose();
    }

    private void checkClose() {
        if (busy()) return;
        closing.stop();
        stage.hide();
        configurationChanged.run();
        var callbacks = List.copyOf(closeCallbacks);
        closeCallbacks.clear();
        callbacks.forEach(Runnable::run);
    }

    void dispose() {
        closing.stop();
        gpuRetry.stop();
        requestCancellation();
        cancellation.cancel();
        accelerationSetup.cancelProcess();
        if (loadingTask != null) loadingTask.cancel();
        worker.shutdownNow();
    }

    private void updateControls() {
        boolean loading = loadingTask != null || gpuRetry.getStatus() == javafx.animation.Animation.Status.RUNNING;
        boolean applying = provisioning || recordingDecision;
        boolean llamaBusy = llamaPane != null && llamaPane.busy();
        boolean anyBusy = applying || llamaBusy;
        start.setDisable(!loaded || loading || anyBusy);
        skip.setDisable(loading || anyBusy);
        reload.setVisible(loaded && !loading && !anyBusy);
        reload.setManaged(reload.isVisible());
        retry.setVisible(!loaded && !loading && !anyBusy);
        retry.setManaged(retry.isVisible());
        cancel.setVisible(provisioning);
        cancel.setManaged(provisioning);
        cancel.setDisable(cancellation.getAsBoolean());
        choices.setDisable(applying);
        acceleration.setDisable(applying || loading);
        restart.setVisible(restartRequired && restartCore != null);
        restart.setDisable(anyBusy || loading);
        if (llamaPane != null) llamaPane.setDisable(applying);
    }

    private void showProgress(boolean visible) {
        progress.setVisible(visible);
        progress.setManaged(visible);
    }

    private static String message(Throwable failure) {
        if (failure == null) return "Unknown error.";
        return failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
    }

    static String formatBytes(long bytes) {
        return ResourceFileTransfer.formatBytes(bytes);
    }

    private static String formatHardware(SystemResources resources) {
        var parts = new ArrayList<String>();
        if (resources.installed() != null) {
            parts.add(resources.installed().logicalProcessors() + " CPUs");
            if (resources.installed().memoryBytes() != null) {
                Long free = resources.available() == null ? null : resources.available().freeMemoryBytes();
                parts.add((free == null ? "" : formatBytes(free) + " free / ")
                    + formatBytes(resources.installed().memoryBytes()) + " RAM");
            }
        }
        for (var gpu : resources.gpus()) {
            parts.add(gpu.name() + (gpu.totalMemoryBytes() == null ? ""
                : " · " + (gpu.freeMemoryBytes() == null ? "" : formatBytes(gpu.freeMemoryBytes()) + " free / ")
                    + formatBytes(gpu.totalMemoryBytes()) + " VRAM"));
        }
        if (resources.gpus().isEmpty()) parts.add(resources.gpuObservationComplete() ? "No GPU observed" : "Graphics detection pending");
        if (resources.available() != null && resources.available().disk() != null
            && resources.available().disk().usableBytes() != null) {
            parts.add(formatBytes(resources.available().disk().usableBytes()) + " usable disk");
        }
        return String.join(" · ", parts);
    }

    private static String displayPath(String value) {
        try {
            Path name = Path.of(value).getFileName();
            return name == null ? value : name.toString();
        } catch (IllegalArgumentException invalid) {
            return value;
        }
    }

    private final class CapabilityRow {
        final CapabilityOptions options;
        final VBox card;
        final ComboBox<Action> action = new ComboBox<>();
        final ComboBox<Recommendation> recommendation = new ComboBox<>();
        final Map<String, TextField> paths = new LinkedHashMap<>();
        final VBox local = new VBox(5);
        final VBox download = new VBox(5);
        final Label details = new Label();
        final Label outcome = new Label();

        CapabilityRow(CapabilityOptions options) {
            this.options = options;
            var heading = new Label(options.capability().title());
            heading.getStyleClass().add("dashboard-section-title");
            outcome.setWrapText(true);
            outcome.getStyleClass().add("dashboard-muted");
            var configured = options.configuredValues().entrySet().stream()
                .filter(entry -> entry.getValue() != null && !entry.getValue().isBlank()).toList();
            String currentPaths = configured.stream().map(entry -> displayPath(entry.getValue()))
                .collect(java.util.stream.Collectors.joining(" · "));
            if (configured.isEmpty()) {
                outcome.setText(options.configured() ? "Existing local resources configured." : "No usable resources configured.");
            } else {
                String issue = options.validationMessage();
                outcome.setText(options.configured() ? "Configured · " + currentPaths
                    : "Existing paths need attention · " + currentPaths
                        + (issue == null || issue.isBlank() ? "" : "\n" + issue));
                outcome.setTooltip(new Tooltip(configured.stream()
                    .map(entry -> entry.getKey() + " = " + entry.getValue())
                    .collect(java.util.stream.Collectors.joining("\n"))));
            }

            action.getItems().add(Action.SKIP);
            if (!options.recommendations().isEmpty()) action.getItems().add(Action.DOWNLOAD);
            if (!options.localFields().isEmpty()) action.getItems().add(Action.USE_LOCAL);
            action.setConverter(new StringConverter<>() {
                @Override public String toString(Action choice) {
                    if (choice == null) return "";
                    return switch (choice) {
                        case SKIP -> options.configured() ? "Keep current" : "Skip";
                        case DOWNLOAD -> "Download";
                        case USE_LOCAL -> "Use local files";
                    };
                }
                @Override public Action fromString(String value) { return null; }
            });
            action.setMaxWidth(Double.MAX_VALUE);
            action.setId("setup-action-" + options.capability().name().toLowerCase(java.util.Locale.ROOT));

            recommendation.getItems().setAll(options.recommendations());
            recommendation.setConverter(new StringConverter<>() {
                @Override public String toString(Recommendation item) {
                    if (item == null) return "";
                    return item.title() + (item.id().equals(options.suggestedId()) ? " (recommended)" : "");
                }
                @Override public Recommendation fromString(String value) { return null; }
            });
            recommendation.setMaxWidth(Double.MAX_VALUE);
            recommendation.setValue(options.recommendations().stream()
                .filter(item -> item.id().equals(options.suggestedId())).findFirst()
                .orElse(options.recommendations().isEmpty() ? null : options.recommendations().getFirst()));
            recommendation.valueProperty().addListener((o, previous, current) -> showRecommendation());
            details.setWrapText(true);
            details.getStyleClass().add("dashboard-muted");
            download.getChildren().addAll(recommendation, details);
            showRecommendation();

            for (var field : options.localFields()) {
                var text = new TextField(options.configuredValues().getOrDefault(field.key(), ""));
                text.setPromptText(field.directory() ? "Existing folder" : "Existing file");
                text.setUserData(field.key());
                paths.put(field.key(), text);
                var browse = new Button("Browse…");
                browse.setOnAction(event -> {
                    Path selected = field.directory()
                        ? InputMediaSupport.chooseDirectory(text, field.label())
                        : InputMediaSupport.chooseOpenFile(text, field.label(),
                            new FileChooser.ExtensionFilter("All files", "*.*"));
                    if (selected != null) text.setText(selected.toAbsolutePath().toString());
                });
                InputMediaSupport.attachDropTarget(text, path -> text.setText(path.toAbsolutePath().toString()));
                HBox.setHgrow(text, Priority.ALWAYS);
                var pathRow = new HBox(6, text, browse);
                pathRow.setAlignment(Pos.CENTER_LEFT);
                local.getChildren().addAll(new Label(field.label() + (field.required() ? "" : " (optional)")), pathRow);
            }

            var top = new HBox(8, heading, new Region(), action);
            top.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(top.getChildren().get(1), Priority.ALWAYS);
            card = new VBox(7, top, outcome, download, local);
            card.getStyleClass().add("dashboard-card");
            card.setId("setup-capability-" + options.capability().name().toLowerCase(java.util.Locale.ROOT));
            Action initial = options.configured() || options.suggestedId() == null
                ? Action.SKIP : recommendation.getValue() == null ? Action.SKIP : Action.DOWNLOAD;
            action.setValue(initial);
            action.valueProperty().addListener((o, previous, selected) -> updateVisibility());
            updateVisibility();
        }

        private void showRecommendation() {
            Recommendation item = recommendation.getValue();
            if (item == null) {
                details.setText("No download recommendation is available.");
                return;
            }
            var parts = new ArrayList<String>();
            if (item.description() != null && !item.description().isBlank()) parts.add(item.description());
            if (item.downloadBytes() > 0) parts.add("Download " + formatBytes(item.downloadBytes()));
            if (item.diskBytes() > 0) parts.add("Disk " + formatBytes(item.diskBytes()));
            if (item.minimumMemoryBytes() > 0) parts.add("Memory suggestion " + formatBytes(item.minimumMemoryBytes()));
            if (item.license() != null && !item.license().isBlank()) parts.add("License " + item.license());
            if (item.sourceUrl() != null && !item.sourceUrl().isBlank()) parts.add("Source " + item.sourceUrl());
            details.setText(String.join(" · ", parts));
        }

        private void updateVisibility() {
            download.setVisible(action.getValue() == Action.DOWNLOAD);
            download.setManaged(download.isVisible());
            local.setVisible(action.getValue() == Action.USE_LOCAL);
            local.setManaged(local.isVisible());
        }

        Selection selection() {
            Action chosen = action.getValue();
            if (chosen == Action.DOWNLOAD) {
                var item = recommendation.getValue();
                if (item == null) throw new IllegalArgumentException("Select a model for " + options.capability().title());
                return new Selection(options.capability(), chosen, item.id(), Map.of());
            }
            if (chosen == Action.USE_LOCAL) {
                var values = new LinkedHashMap<String, Path>();
                for (var field : options.localFields()) {
                    String raw = paths.get(field.key()).getText().strip();
                    if (raw.isEmpty() && field.required()) {
                        throw new IllegalArgumentException("Choose " + field.label() + " for " + options.capability().title());
                    }
                    if (!raw.isEmpty()) {
                        try {
                            values.put(field.key(), root.resolve(Path.of(raw)).normalize());
                        } catch (IllegalArgumentException malformed) {
                            throw new IllegalArgumentException("Invalid path for " + field.label(), malformed);
                        }
                    }
                }
                return new Selection(options.capability(), chosen, null, Map.copyOf(values));
            }
            return new Selection(options.capability(), Action.SKIP, null, Map.of());
        }

        void present(Outcome result) {
            outcome.setText(result.message());
            if (!result.success()) {
                if (!outcome.getStyleClass().contains("status-offline")) outcome.getStyleClass().add("status-offline");
            } else {
                outcome.getStyleClass().remove("status-offline");
                action.setValue(Action.SKIP);
            }
        }
    }
}
