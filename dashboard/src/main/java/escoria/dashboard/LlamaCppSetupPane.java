package escoria.dashboard;

import escoria.protocol.SystemResources;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

/** Optional setup of a local language model and its standalone llama.cpp runtime. */
final class LlamaCppSetupPane extends VBox {
    private final LlamaCppSetup setup;
    private final SystemResources resources;
    private final Runnable configurationChanged;
    private final Runnable busyChanged;
    private final TextField binaryPath = new TextField();
    private final TextField modelPath = new TextField();
    private final ComboBox<LlamaCppSetup.RuntimeOption> runtimes = new ComboBox<>();
    private final ComboBox<LlamaCppSetup.ModelOption> models = new ComboBox<>();
    private final TextField repository = new TextField();
    private final Label runtimeHint = new Label();
    private final Label modelHint = new Label();
    private final Label status = new Label();
    private final ProgressIndicator progress = new ProgressIndicator();
    private final VBox fields = new VBox(8);
    private final Button cancelButton = new Button("Cancel current action");
    private final Button installAndDownload = new Button("Install runtime and download model");
    private final Button linkDetected = new Button("Use detected runtime");
    private Path detectedRuntime;
    private LlamaCppSetup.RuntimeOption pendingRuntime;
    private final Button installRuntime = new Button("Install selected runtime");
    private final Button downloadModel = new Button("Download selected model");
    private final ResourceFileTransfer.Cancellation cancellation = new ResourceFileTransfer.Cancellation();
    private final AtomicReference<String> pendingProgress = new AtomicReference<>();
    private final AtomicBoolean progressQueued = new AtomicBoolean();
    private volatile Thread worker;

    LlamaCppSetupPane(Path root, SystemResources resources) {
        this(root, resources, () -> {}, () -> {});
    }

    LlamaCppSetupPane(Path root, SystemResources resources, Runnable configurationChanged) {
        this(root, resources, configurationChanged, () -> {});
    }

    LlamaCppSetupPane(Path root, SystemResources resources, Runnable configurationChanged, Runnable busyChanged) {
        super(10);
        this.resources = resources;
        this.configurationChanged = configurationChanged == null ? () -> {} : configurationChanged;
        this.busyChanged = busyChanged == null ? () -> {} : busyChanged;
        setup = new LlamaCppSetup(root);
        setPadding(new Insets(10));
        var description = new Label("Optional support for local language-model generation. Install a recommended runtime and model, or reuse files you already have. Basic escorIA features work independently.");
        description.setWrapText(true);
        binaryPath.setEditable(false);
        binaryPath.setPromptText("No llama.cpp runtime selected");
        modelPath.setEditable(false);
        modelPath.setPromptText("No local GGUF model selected");
        repository.setPromptText("Hugging Face repository, e.g. owner/model:Q4_K_M");
        runtimes.setMaxWidth(Double.MAX_VALUE);
        models.setMaxWidth(Double.MAX_VALUE);
        runtimeHint.setWrapText(true);
        modelHint.setWrapText(true);
        status.setWrapText(true);
        configureChoices();
        Button browseBinary = new Button("Use existing…");
        browseBinary.setOnAction(event -> browseRuntime());
        Button browseModel = new Button("Use existing…");
        browseModel.setOnAction(event -> browseModel());
        HBox.setHgrow(binaryPath, Priority.ALWAYS);
        HBox.setHgrow(modelPath, Priority.ALWAYS);
        linkDetected.setVisible(false);
        linkDetected.managedProperty().bind(linkDetected.visibleProperty());
        linkDetected.setOnAction(event -> linkRuntime(detectedRuntime));
        HBox binaryRow = new HBox(6, binaryPath, linkDetected, browseBinary);
        HBox modelRow = new HBox(6, modelPath, browseModel);
        HBox.setHgrow(runtimes, Priority.ALWAYS);
        installRuntime.setOnAction(event -> installSelectedRuntime());
        downloadModel.setOnAction(event -> downloadSelectedModel());
        installAndDownload.setOnAction(event -> installRuntimeAndModel());
        cancelButton.setOnAction(event -> cancel());
        progress.setMaxSize(28, 28);
        progress.setProgress(ProgressIndicator.INDETERMINATE_PROGRESS);
        progress.setVisible(false);
        progress.managedProperty().bind(progress.visibleProperty());
        cancelButton.setDisable(true);
        fields.getChildren().addAll(new Label("Local language runtime"), binaryRow,
            new HBox(6, runtimes, installRuntime), runtimeHint, new Label("Local language model"),
            modelRow, models, modelHint, repository, installAndDownload, downloadModel);
        getChildren().addAll(description, fields, new HBox(8, progress, cancelButton), status);
        refreshButtons();
        initialize();
    }

    private void configureChoices() {
        runtimes.setConverter(new StringConverter<>() {
            public String toString(LlamaCppSetup.RuntimeOption option) {
                return option == null ? "" : option.title() + " · " + LlamaCppSetup.formatBytes(option.bytes());
            }
            public LlamaCppSetup.RuntimeOption fromString(String value) { return null; }
        });
        models.setConverter(new StringConverter<>() {
            public String toString(LlamaCppSetup.ModelOption option) {
                return option == null ? "" : option.title() + " · approx. " + LlamaCppSetup.formatBytes(option.bytes());
            }
            public LlamaCppSetup.ModelOption fromString(String value) { return null; }
        });
        runtimes.valueProperty().addListener((o, previous, option) -> {
            var recommended = LlamaCppSetup.recommendedRuntime(runtimes.getItems(), resources);
            runtimeHint.setText(option == null ? "Select a runtime compatible with this computer."
                : option.equals(recommended) ? "Recommended for the detected hardware and driver."
                : "Selected runtime will be checked against this computer during installation.");
            refreshButtons();
        });
        models.valueProperty().addListener((o, previous, option) -> {
            if (option != null) {
                repository.setText(option.repository());
                modelHint.setText("License: " + option.license() + ". Recommended available memory: about "
                    + LlamaCppSetup.formatBytes(option.minimumAvailableMemoryBytes())
                    + (option.minimumAvailableGpuMemoryBytes() == null ? "" : "; estimated VRAM for GPU offload: "
                    + LlamaCppSetup.formatBytes(option.minimumAvailableGpuMemoryBytes())) + ".");
            }
        });
        binaryPath.textProperty().addListener((o, previous, value) -> refreshButtons());
        repository.textProperty().addListener((o, previous, value) -> refreshButtons());
    }

    private record Initial(LlamaCppSetup.Catalog catalog, Path configured, Path detected, Path model) {}

    private void initialize() {
        start("Checking existing language-model resources…", cancelled -> {
            var catalog = setup.catalog();
            return new Initial(catalog, setup.configuredBinary().orElse(null), setup.detectBinary().orElse(null),
                setup.configuredModel().orElse(null));
        }, initial -> {
            var available = LlamaCppSetup.runtimes(initial.catalog());
            runtimes.getItems().setAll(available);
            runtimes.setValue(LlamaCppSetup.recommendedRuntime(available, resources));
            if (runtimes.getValue() == null) runtimeHint.setText("Use an existing runtime on this operating system.");
            models.getItems().setAll(initial.catalog().models());
            models.setValue(LlamaCppSetup.recommendedModel(initial.catalog().models(), resources, runtimes.getValue()));
            if (initial.configured() != null) binaryPath.setText(initial.configured().toString());
            else if (initial.detected() != null) {
                detectedRuntime = initial.detected();
                linkDetected.setTooltip(new Tooltip(detectedRuntime.toString()));
                linkDetected.setVisible(true);
            }
            if (initial.model() != null) modelPath.setText(initial.model().toString());
            status.setText(initial.configured() != null ? "Runtime configured."
                : detectedRuntime != null ? "Existing llama.cpp found at " + detectedRuntime + ". Select it explicitly or install a runtime."
                : "Install a runtime to download a language model, or reuse your own files.");
            configurationChanged.run();
        });
    }

    private void browseRuntime() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select the local llama.cpp executable");
        if (LlamaCppSetup.prefersWindowsExecutableFilter()) {
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Executables", "*.exe"));
        }
        var selected = chooser.showOpenDialog(getScene().getWindow());
        if (selected == null) return;
        linkRuntime(selected.toPath());
    }

    private void linkRuntime(Path binary) {
        start("Configuring llama.cpp executable…", cancelled -> setup.useBinary(binary, cancelled), path -> {
            binaryPath.setText(path.toString());
            linkDetected.setVisible(false);
            pendingRuntime = null;
            status.setText("Runtime selected and configured.");
            configurationChanged.run();
        });
    }

    private void browseModel() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select the local GGUF model file");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("GGUF model", "*.gguf"));
        var selected = chooser.showOpenDialog(getScene().getWindow());
        if (selected == null) return;
        var runtime = pendingRuntime;
        Path binary = runtime == null ? null : Path.of(binaryPath.getText());
        start("Checking model…", cancelled -> runtime == null
            ? new LlamaCppSetup.ModelActivation(setup.useModel(selected.toPath()), LlamaCppSetup.VerificationStatus.UNVERIFIED)
            : setup.useModel(selected.toPath(), binary, runtime, this::report, cancelled), result -> {
            pendingRuntime = null;
            modelPath.setText(result.model().toString());
            status.setText(switch (result.status()) {
                case UNVERIFIED -> "GGUF model selected and configured (inference not verified).";
                case CPU_VERIFIED -> "Model configured (verified on CPU; GPU offload was not used).";
                case GPU_OFFLOADED -> "Model verified with GPU offload and configured.";
            });
            configurationChanged.run();
        });
    }

    private void installSelectedRuntime() {
        var option = runtimes.getValue();
        if (option == null) return;
        start("Installing " + option.title() + "…", cancelled -> setup.installRuntime(option, this::report, cancelled, true), path -> {
            binaryPath.setText(path.toString());
            linkDetected.setVisible(false);
            pendingRuntime = "CPU".equalsIgnoreCase(option.backend()) ? null : option;
            status.setText("Runtime verified and configured. You can now download or select a GGUF model.");
            configurationChanged.run();
        });
    }

    private void downloadSelectedModel() {
        String selectedRepository = repository.getText().strip();
        Path binary = Path.of(binaryPath.getText());
        var option = models.getValue();
        String file = option != null && selectedRepository.equals(option.repository()) ? option.file() : null;
        var runtime = pendingRuntime;
        start("Downloading model…", cancelled ->
            setup.downloadModelWithResult(binary, selectedRepository, file, this::report, cancelled, runtime), result -> {
            modelPath.setText(result.model().toString());
            pendingRuntime = null;
            status.setText(switch (result.status()) {
                case UNVERIFIED -> "Model downloaded and configured (inference not verified). The local llama.cpp cache can be reused by other tools.";
                case CPU_VERIFIED -> "Model downloaded and configured (verified on CPU; GPU offload was not used). The local llama.cpp cache can be reused by other tools.";
                case GPU_OFFLOADED -> "Model downloaded, verified with GPU offload, and configured. The local llama.cpp cache can be reused by other tools.";
            });
            configurationChanged.run();
        });
    }

    private void installRuntimeAndModel() {
        var runtime = runtimes.getValue();
        if (runtime == null) return;
        String selectedRepository = repository.getText().strip();
        var option = models.getValue();
        String file = option != null && selectedRepository.equals(option.repository()) ? option.file() : null;
        var verification = "CPU".equalsIgnoreCase(runtime.backend()) ? null : runtime;
        start("Installing " + runtime.title() + "…", cancelled -> {
            Path binary = setup.installRuntime(runtime, this::report, cancelled, true);
            // The verified runtime is now activated and reusable if the subsequent model action fails.
            Platform.runLater(() -> {
                binaryPath.setText(binary.toString());
                pendingRuntime = verification;
                linkDetected.setVisible(false);
                configurationChanged.run();
            });
            return setup.downloadModelWithResult(binary, selectedRepository, file, this::report, cancelled, verification);
        }, result -> {
            modelPath.setText(result.model().toString());
            pendingRuntime = null;
            status.setText(switch (result.status()) {
                case UNVERIFIED -> "Runtime and model installed and configured (inference not verified).";
                case CPU_VERIFIED -> "Runtime and model installed and configured (verified on CPU; GPU offload was not used).";
                case GPU_OFFLOADED -> "Runtime and model installed, configured, and verified with GPU offload.";
            });
            configurationChanged.run();
        });
    }

    private void refreshButtons() {
        installAndDownload.setDisable(runtimes.getValue() == null || repository.getText().isBlank());
        installRuntime.setDisable(runtimes.getValue() == null);
        downloadModel.setDisable(binaryPath.getText().isBlank() || repository.getText().isBlank());
    }

    interface SetupAction<T> { T run(BooleanSupplier cancelled) throws Exception; }

    private <T> void start(String message, SetupAction<T> action, Consumer<T> success) {
        if (busy()) return;
        cancellation.reset();
        fields.setDisable(true);
        cancelButton.setDisable(false);
        progress.setVisible(true);
        status.setText(message);
        worker = Thread.ofPlatform().daemon().name("escoria-llama-setup").unstarted(() -> {
            T result = null;
            Exception failure = null;
            try { result = action.run(cancellation); }
            catch (Exception problem) { failure = problem; }
            T completed = result;
            Exception problem = failure;
            Platform.runLater(() -> {
                worker = null;
                fields.setDisable(false);
                progress.setVisible(false);
                cancelButton.setDisable(true);
                if (problem instanceof CancellationException || cancellation.getAsBoolean()) status.setText("Action cancelled.");
                else if (problem != null) status.setText(problem.getMessage() == null ? problem.toString() : problem.getMessage());
                else success.accept(completed);
                refreshButtons();
                busyChanged.run();
            });
        });
        busyChanged.run();
        worker.start();
    }

    private void report(String message) {
        pendingProgress.set(message);
        if (progressQueued.compareAndSet(false, true)) {
            Platform.runLater(() -> {
                progressQueued.set(false);
                String latest = pendingProgress.getAndSet(null);
                if (busy() && latest != null && !cancellation.getAsBoolean()) status.setText(latest);
            });
        }
    }

    boolean busy() { return worker != null; }

    void cancel() {
        Thread running = worker;
        if (running == null) return;
        cancellation.cancel();
        cancelButton.setDisable(true);
        status.setText("Cancelling…");
        setup.cancelProcess();
        running.interrupt();
    }
}
