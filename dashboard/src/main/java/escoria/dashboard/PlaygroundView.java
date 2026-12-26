package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
import escoria.protocol.TypeDTO;

import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.util.Duration;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Direct computational experimentation with available
 * Operations and Routines.
 */
public class PlaygroundView extends BorderPane {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final ListView<OperationDTO> operations =
        new ListView<>();
    private final javafx.collections.ObservableList<OperationDTO> discovered =
        FXCollections.observableArrayList();
    private final FilteredList<OperationDTO> available =
        new FilteredList<>(discovered);
    private final ComboBox<String> familyFilter = new ComboBox<>();
    private final TextField search = new TextField();

    private final Label title = new Label();
    private final Label description = new Label();
    private final Label className = new Label();
    private final Label inputType = new Label();
    private final Label outputType = new Label();
    private final Label families = new Label();
    private final Label status = new Label();
    private final OperationInput input = new OperationInput();
    private final Button run = new Button("Run");
    private final Button clearInput = new Button("Clear input");
    private final Button pasteInput = new Button("Paste input");
    private final RunLabels labels = new RunLabels();
    private final RunDetails result = new RunDetails(labels);
    private final Button refreshResult = new Button("Refresh result");
    private final Button compareResult = new Button("Compare");

    private final Button operationDocumentation =
        new Button("Operation documentation");

    private final RunComparison comparison = new RunComparison(this::reuseInput);
    private final TabPane workspace;
    private final Tab comparisonTab;

    private final Map<TypeDTO, Object> savedInputs = new HashMap<>();
    private OperationDTO activeOperation;

    private UUID runId;
    private boolean loaded;
    private boolean loadingOperations;
    private RunDTO pendingInput;
    private boolean observing;
    private boolean loadingResult;
    private boolean finished;

    private final Timeline resultTimer = new Timeline(
        new KeyFrame(Duration.millis(250), event -> {
            if (observing && !finished) {
                refreshResult();
            }
        })
    );

    public PlaygroundView() {

        operations.setItems(available);

        familyFilter.setPromptText("All families");
        familyFilter.setMaxWidth(Double.MAX_VALUE);
        familyFilter.setMinWidth(0);
        HBox.setHgrow(familyFilter, Priority.ALWAYS);
        familyFilter.setCellFactory(view -> familyCell());
        familyFilter.setButtonCell(familyCell());
        familyFilter.valueProperty().addListener(
            (observable, previous, selected) -> filterOperations()
        );

        search.setPromptText("Find Operation");
        search.textProperty().addListener(
            (observable, previous, value) -> filterOperations()
        );

        var clearFamily = new Button("All");
        clearFamily.setMinWidth(Region.USE_PREF_SIZE);
        clearFamily.setOnAction(event -> familyFilter.setValue(null));

        operations.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(
                OperationDTO operation, boolean empty
            ) {
                super.updateItem(operation, empty);

                String label = empty || operation == null
                    ? null
                    : (operation.title() != null && !operation.title().isBlank()
                        ? operation.title()
                        : ClassNames.display(operation.className()));
                setText(label);
                if (empty || operation == null) {
                    setTooltip(null);
                } else {
                    String tip = operation.description() != null && !operation.description().isBlank()
                        ? operation.description() + "\n(" + operation.className() + ")"
                        : operation.className();
                    setTooltip(new Tooltip(tip));
                }
            }
        });

        operations.getSelectionModel()
            .selectedItemProperty()
            .addListener((observable, previous, selected) ->
                showOperation(selected));

        var refresh = new Button("Refresh");
        refresh.setMinWidth(Region.USE_PREF_SIZE);
        refresh.setOnAction(event -> refresh());

        var documentation = new Button("Documentation");
        documentation.setMinWidth(Region.USE_PREF_SIZE);
        documentation.setOnAction(event -> openDocumentation(null));
        operationDocumentation.setMinWidth(Region.USE_PREF_SIZE);
        operationDocumentation.setDisable(true);
        operationDocumentation.setOnAction(event -> {
            var operation = operations.getSelectionModel().getSelectedItem();
            if (operation != null) {
                openDocumentation(operation.className());
            }
        });

        var discovery = new BorderPane();
        discovery.setMinWidth(0);
        discovery.setMinHeight(0);
        discovery.setTop(new VBox(
            8,
            new FlowPane(8, 4, refresh, documentation),
            new HBox(8, familyFilter, clearFamily),
            search
        ));
        discovery.setCenter(operations);

        run.setMinWidth(Region.USE_PREF_SIZE);
        run.setDisable(true);
        run.setOnAction(event -> execute());

        clearInput.setMinWidth(Region.USE_PREF_SIZE);
        clearInput.setDisable(true);
        clearInput.setOnAction(event -> {
            if (activeOperation != null) {
                savedInputs.remove(activeOperation.inputType());
                input.show(activeOperation.inputType());
            }
        });
        pasteInput.setMinWidth(Region.USE_PREF_SIZE);
        pasteInput.setTooltip(new Tooltip("Paste text or a complete JSON value into this input."));
        pasteInput.setDisable(true);
        pasteInput.setOnAction(event -> pasteInput());
        result.setOnReuseInput(this::reuseInput);

        result.setMinHeight(0);

        refreshResult.setMinWidth(Region.USE_PREF_SIZE);
        refreshResult.setDisable(true);
        refreshResult.setOnAction(event -> refreshResult());

        compareResult.setMinWidth(Region.USE_PREF_SIZE);
        compareResult.setDisable(true);
        compareResult.setOnAction(event -> {
            if (runId != null) {
                compareRun(runId);
            }
        });

        title.setWrapText(true);
        title.setStyle("-fx-font-weight: bold;");
        description.setWrapText(true);
        className.setWrapText(true);
        inputType.setWrapText(true);
        outputType.setWrapText(true);
        families.setWrapText(true);

        var details = new VBox(8,
            new Label("Operation"), title, description, className,
            new Label("Input type"), inputType,
            new Label("Output type"), outputType,
            new Label("Families"), families,
            operationDocumentation,
            new Label("Input"), input
        );

        details.setPadding(new Insets(8));

        var scroll = new ScrollPane(details);
        scroll.setFitToWidth(true);
        scroll.setMinWidth(0);
        scroll.setMinHeight(0);

        var inputActions = new FlowPane(8, 6, run, pasteInput, clearInput);
        inputActions.setPadding(new Insets(6, 8, 6, 8));
        var form = new BorderPane(scroll);
        form.setMinHeight(0);
        form.setBottom(inputActions);

        var resultActions = new FlowPane(8, 6, refreshResult, compareResult);
        resultActions.setPadding(new Insets(6, 8, 6, 8));
        var results = new BorderPane(result);
        results.setMinHeight(0);
        results.setTop(resultActions);

        var execution = new SplitPane(form, results);
        execution.setOrientation(Orientation.VERTICAL);
        execution.setDividerPositions(0.52);
        execution.setMinWidth(0);
        var split = new SplitPane(discovery, execution);
        split.setDividerPositions(0.35);

        setPadding(new Insets(8));
        var executionTab = new Tab("Execution", split);
        comparisonTab = new Tab("Comparison", comparison);

        workspace = new TabPane(
            executionTab,
            comparisonTab
        );

        workspace.setTabClosingPolicy(
            TabPane.TabClosingPolicy.UNAVAILABLE
        );

        comparisonTab.setOnSelectionChanged(event -> {
            if (comparisonTab.isSelected()) {
                comparison.refresh();
            }
        });

        setCenter(workspace);
        setBottom(status);

        resultTimer.setCycleCount(Timeline.INDEFINITE);
    }

    /** Switches to the Comparison tab and brings the given Run into view. */
    public void compareRun(UUID id) {
        if (id == null) {
            return;
        }
        workspace.getSelectionModel().select(comparisonTab);
        comparison.openRun(id);
    }

    public void setObserving(boolean observing) {
        this.observing = observing;
        if (observing) {
            refresh();
            if (!finished) {
                refreshResult();
            }
            resultTimer.play();
        } else {
            resultTimer.stop();
        }
    }

    private ListCell<String> familyCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : ClassNames.display(item));
                setTooltip(empty || item == null ? null : new Tooltip(item));
            }
        };
    }

    private void showOperation(OperationDTO operation) {
        if (activeOperation != null && input.isSupported()) {
            savedInputs.put(activeOperation.inputType(), input.captureDraft());
        }
        activeOperation = operation;

        title.setText(operation == null ? ""
            : (operation.title() != null && !operation.title().isBlank()
                ? operation.title()
                : ClassNames.display(operation.className())));
        description.setText(operation == null || operation.description() == null
            ? "" : operation.description());

        className.setText(operation == null
            ? "" : ClassNames.display(operation.className()));
        className.setTooltip(operation == null ? null
            : new Tooltip(operation.className()));

        inputType.setText(operation == null ? "" : formatTypeWithDescription(operation.inputType()));
        inputType.setTooltip(operation == null ? null
            : new Tooltip(operation.inputType().name()));

        outputType.setText(operation == null ? "" : formatTypeWithDescription(operation.outputType()));
        outputType.setTooltip(operation == null ? null
            : new Tooltip(operation.outputType().name()));

        families.setText(operation == null
            ? "" : String.join(", ", operation.families().stream()
                .map(ClassNames::display).toList()));
        families.setTooltip(operation == null ? null
            : new Tooltip(String.join(", ", operation.families())));

        input.show(operation == null
            ? null : operation.inputType());
        if (operation != null && savedInputs.containsKey(operation.inputType())) {
            input.restoreDraft(savedInputs.get(operation.inputType()));
        }

        operationDocumentation.setDisable(operation == null);
        run.setDisable(!input.isSupported());
        clearInput.setDisable(operation == null || !input.isSupported());
        pasteInput.setDisable(!input.isSupported() || "void".equals(operation.inputType().name())
            || "java.lang.Void".equals(operation.inputType().name()));
        runId = null;
        finished = false;
        refreshResult.setDisable(true);
        compareResult.setDisable(true);
        result.clear();
    }

    private void openDocumentation(String className) {
        try {
            if (className == null) {
                Documentation.open();
            } else {
                Documentation.open(className);
            }
            status.setText("");
        } catch (IOException | UnsupportedOperationException failure) {
            status.setText(failure.getMessage());
        }
    }

    private static String formatTypeWithDescription(TypeDTO type) {
        String display = ClassNames.display(type.name());
        return type.description() != null && !type.description().isBlank()
            ? display + " — " + type.description()
            : display;
    }

    private void filterOperations() {
        var family = familyFilter.getValue();
        var query = search.getText().strip().toLowerCase(Locale.ROOT);

        available.setPredicate(operation ->
            (family == null || operation.families().contains(family))
                && (operation.className().toLowerCase(Locale.ROOT).contains(query)
                    || (operation.title() != null && operation.title().toLowerCase(Locale.ROOT).contains(query))
                    || (operation.description() != null && operation.description().toLowerCase(Locale.ROOT).contains(query)))
        );
    }

    private void refresh() {
        if (loadingOperations) return;
        loadingOperations = true;
        var task = CoreRequest.create(CoreClient::getOperations);

        if (!loaded) {
            setDisable(true);
            status.setText("Loading Operations...");
        }

        task.setOnSucceeded(event -> {
            loadingOperations = false;
            var found = task.getValue();
            labels.update(found);
            if (!loaded || !found.equals(discovered)) {
                var selectedFamily = familyFilter.getValue();
                var families = found.stream()
                    .flatMap(operation -> operation.families().stream())
                    .distinct()
                    .sorted()
                    .toList();

                familyFilter.getItems().setAll(families);
                familyFilter.setValue(
                    families.contains(selectedFamily) ? selectedFamily : null
                );

                discovered.setAll(found);
                filterOperations();
            }
            loaded = true;
            setDisable(false);
            status.setText("");
            applyRecordedInput();
        });

        task.setOnFailed(event -> {
            loadingOperations = false;
            pendingInput = null;
            setDisable(false);
            status.setText(task.getException().toString());
        });

        var thread = new Thread(task, "Operation discovery");
        thread.setDaemon(true);
        thread.start();
    }

    public void reuseInput(RunDTO run) {
        pendingInput = run;
        workspace.getSelectionModel().selectFirst();
        if (!loadingOperations) {
            refresh();
        }
    }

    private void applyRecordedInput() {
        var recorded = pendingInput;
        pendingInput = null;
        if (recorded == null) return;

        var operation = discovered.stream()
            .filter(candidate -> candidate.className().equals(recorded.operationClass()))
            .findFirst().orElse(null);
        if (operation == null) {
            status.setText("The Operation for this Run is no longer available.");
            return;
        }

        try {
            var draft = OperationInput.recordedDraft(operation.inputType(), recorded.input());
            search.clear();
            familyFilter.setValue(null);
            operations.getSelectionModel().select(operation);
            operations.scrollTo(operation);
            applyDraft(operation.inputType(), draft);
            status.setText("Recorded input loaded. Edit it or run the Operation.");
        } catch (IllegalArgumentException failure) {
            status.setText("Could not reuse this input: " + failure.getMessage());
        }
    }

    private void pasteInput() {
        if (activeOperation == null) return;
        var contents = Clipboard.getSystemClipboard().getString();
        if (contents == null) {
            status.setText("The clipboard contains no text.");
            return;
        }
        var type = activeOperation.inputType();
        try {
            boolean plainText = type.enumValues() != null || switch (type.name()) {
                case "java.lang.String", "java.nio.file.Path", "java.time.Instant", "java.util.UUID",
                     "java.lang.Character", "char" -> true;
                default -> false;
            };
            JsonNode value = plainText ? JSON.valueToTree(contents)
                : JSON.readTree(contents);
            var draft = OperationInput.recordedDraft(type, value);
            applyDraft(type, draft);
            status.setText("Input pasted.");
        } catch (IllegalArgumentException | JacksonException failure) {
            status.setText("Could not paste this input: " + failure.getMessage());
        }
    }

    private void applyDraft(TypeDTO type, Object draft) {
        input.show(type);
        input.restoreDraft(draft);
        savedInputs.put(type, input.captureDraft());
    }

    private void execute() {
        var operation =
            operations.getSelectionModel().getSelectedItem();

        if (operation == null || !input.isSupported()) {
            return;
        }

        Object value;

        try {
            value = input.getValue();
        } catch (IllegalArgumentException failure) {
            status.setText(failure.getMessage());
            return;
        }
        savedInputs.put(operation.inputType(), input.captureDraft());

        var task = CoreRequest.create(client ->
            client.run(operation.className(), value, "dashboard")
        );

        setDisable(true);
        status.setText("Submitting Run...");

        task.setOnSucceeded(event -> {
            runId = task.getValue();
            finished = false;
            result.showMessage("Run submitted");

            refreshResult.setDisable(false);
            compareResult.setDisable(false);
            setDisable(false);

            refreshResult();
        });

        task.setOnFailed(event -> {
            setDisable(false);
            status.setText(task.getException().toString());
        });

        var thread = new Thread(task, "Operation request");
        thread.setDaemon(true);
        thread.start();
    }

    private void refreshResult() {
        if (runId == null || loadingResult) {
            return;
        }

        var id = runId;
        var task = CoreRequest.create(client -> client.getRun(id));
        loadingResult = true;

        task.setOnSucceeded(event -> {
            loadingResult = false;

            // Ignore responses belonging to a previously selected or submitted Run.
            if (!id.equals(runId)) {
                return;
            }

            var recorded = task.getValue();
            if (recorded == null) {
                result.showMessage("Run: " + id + "\nRun information not available.");
            } else {
                result.show(recorded);
                finished = recorded.finishedAt() != null;
            }

            status.setText("");
        });

        task.setOnFailed(event -> {
            loadingResult = false;
            if (id.equals(runId)) {
                status.setText(task.getException().toString());
            }
        });

        var thread = new Thread(task, "Run result");
        thread.setDaemon(true);
        thread.start();
    }
}
