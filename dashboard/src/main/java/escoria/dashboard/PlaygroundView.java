package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.FieldDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
import escoria.protocol.TypeDTO;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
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
import javafx.geometry.Pos;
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
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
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

    private record ReuseTarget(FieldDTO field, boolean appendElement, Object draftValue) {
        String label() {
            String typeLabel = ClassNames.display(field.type().name());
            return appendElement
                ? field.name() + " — append item ("
                    + ClassNames.display(field.type().elementType().name()) + " → " + typeLabel + ")"
                : field.name() + " — set (" + typeLabel + ")";
        }

        @Override
        public String toString() {
            return label();
        }
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final ListView<OperationDTO> operations =
        new ListView<>();
    private final javafx.collections.ObservableList<OperationDTO> discovered =
        FXCollections.observableArrayList();
    private final FilteredList<OperationDTO> available =
        new FilteredList<>(discovered);
    private final ComboBox<String> familyFilter = new ComboBox<>();
    private final TextField search = new TextField();

    private final Label title = new Label("Select an Operation");
    private final Label description = new Label();
    private final Label className = new Label();
    private final Label inputType = new Label();
    private final Label outputType = new Label();
    private final Label families = new Label();
    private final TitledPane contractDetails;
    private final Label inputHeader = new Label("Input");
    private final Label status = new Label();
    private final OperationInput input = new OperationInput();
    private final Button run = new Button("Run");
    private final Button clearInput = new Button("Clear input");
    private final Button pasteInput = new Button("Paste input");
    private final RunLabels labels = new RunLabels();
    private final RunDetails result = new RunDetails(labels);
    private final Button refreshResult = new Button("Refresh result");
    private final Button compareResult = new Button("Compare");

    private final VBox reuseBar = new VBox(6);
    private final Label reuseMessage = new Label();
    private final ComboBox<ReuseTarget> reuseTargetBox = new ComboBox<>();
    private final Button applyReuse = new Button("Apply");
    private final Button dismissReuse = new Button("Dismiss");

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
    private JsonNode pendingReuseValue;
    private JsonNode choosingValue;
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
        var css = PlaygroundView.class.getResource("direct-use.css");
        if (css != null) {
            getStylesheets().add(css.toExternalForm());
        }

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
                input.clear();
            }
        });
        pasteInput.setMinWidth(Region.USE_PREF_SIZE);
        pasteInput.setTooltip(new Tooltip("Paste text or a complete JSON value into this input."));
        pasteInput.setDisable(true);
        pasteInput.setOnAction(event -> pasteInput());
        result.setOnReuseInput(this::reuseInput);
        result.setOnReuseValue(this::reuseValue);
        comparison.setOnReuseValue(this::reuseValue);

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
        title.setMinWidth(0);
        title.setStyle("-fx-font-weight: bold; -fx-font-size: 13.5px;");
        HBox.setHgrow(title, Priority.ALWAYS);

        description.setWrapText(true);
        description.setStyle("-fx-opacity: 0.85;");
        description.managedProperty().bind(description.visibleProperty());
        description.setVisible(false);

        className.setWrapText(true);
        inputType.setWrapText(true);
        outputType.setWrapText(true);
        families.setWrapText(true);

        var labelCol = new ColumnConstraints();
        labelCol.setMinWidth(Region.USE_PREF_SIZE);
        var valueCol = new ColumnConstraints();
        valueCol.setHgrow(Priority.ALWAYS);
        valueCol.setMinWidth(0);

        var contractGrid = new GridPane();
        contractGrid.getColumnConstraints().addAll(labelCol, valueCol);
        contractGrid.setHgap(12);
        contractGrid.setVgap(6);
        contractGrid.addRow(0, new Label("Class"), className);
        contractGrid.addRow(1, new Label("Input type"), inputType);
        contractGrid.addRow(2, new Label("Output type"), outputType);
        contractGrid.addRow(3, new Label("Families"), families);

        var contractBox = new VBox(8, contractGrid, operationDocumentation);
        contractDetails = new TitledPane("Contract details", contractBox);
        contractDetails.getStyleClass().add("direct-use-section");
        contractDetails.setExpanded(false);
        contractDetails.managedProperty().bind(contractDetails.visibleProperty());
        contractDetails.setVisible(false);

        reuseMessage.setWrapText(true);
        reuseTargetBox.setMaxWidth(Double.MAX_VALUE);
        reuseTargetBox.managedProperty().bind(reuseTargetBox.visibleProperty());
        reuseTargetBox.setVisible(false);
        applyReuse.setMinWidth(Region.USE_PREF_SIZE);
        applyReuse.setOnAction(event -> applyReuseAction());
        dismissReuse.setMinWidth(Region.USE_PREF_SIZE);
        dismissReuse.setOnAction(event -> {
            clearReuseBanner();
            status.setText("Reused value dismissed.");
        });
        var reuseActions = new HBox(6, reuseTargetBox, applyReuse, dismissReuse);
        reuseActions.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(reuseTargetBox, Priority.ALWAYS);
        reuseBar.getStyleClass().add("result-summary-card");
        reuseBar.getChildren().addAll(reuseMessage, reuseActions);
        reuseBar.managedProperty().bind(reuseBar.visibleProperty());
        reuseBar.setVisible(false);

        var inputActions = new HBox(6, run, pasteInput, clearInput);
        inputActions.setAlignment(Pos.CENTER_RIGHT);
        inputActions.setMinWidth(Region.USE_PREF_SIZE);

        var titleBar = new HBox(8, title, inputActions);
        titleBar.setAlignment(Pos.CENTER_LEFT);

        var headerBox = new VBox(6, titleBar, description, reuseBar);
        headerBox.setPadding(new Insets(8, 8, 6, 8));

        inputHeader.setStyle("-fx-font-weight: bold;");
        inputHeader.managedProperty().bind(inputHeader.visibleProperty());
        inputHeader.setVisible(false);

        var details = new VBox(8, contractDetails, inputHeader, input);
        details.setPadding(new Insets(4, 8, 8, 8));

        var scroll = new ScrollPane(details);
        scroll.setFitToWidth(true);
        scroll.setMinWidth(0);
        scroll.setMinHeight(0);

        var form = new BorderPane(scroll);
        form.setMinHeight(0);
        form.setTop(headerBox);

        var resultActions = new FlowPane(8, 6, refreshResult, compareResult);
        resultActions.setPadding(new Insets(6, 8, 6, 8));
        var results = new BorderPane(result);
        results.setMinHeight(0);
        results.setTop(resultActions);

        var execution = new SplitPane(form, results);
        execution.setOrientation(Orientation.VERTICAL);
        execution.setDividerPositions(0.46);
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
        choosingValue = null;
        reuseTargetBox.getItems().clear();

        title.setText(operation == null ? "Select an Operation" : displayTitle(operation));
        String desc = operation == null || operation.description() == null ? "" : operation.description();
        description.setText(desc);
        description.setVisible(!desc.isBlank());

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

        contractDetails.setVisible(operation != null);
        if (operation == null) {
            contractDetails.setExpanded(false);
        }
        inputHeader.setVisible(operation != null);

        input.show(operation == null ? null : operation.inputType(), operation);
        if (operation != null && savedInputs.containsKey(operation.inputType())) {
            input.restoreDraft(savedInputs.get(operation.inputType()));
        }

        operationDocumentation.setDisable(operation == null);
        run.setDisable(!input.isSupported());
        clearInput.setDisable(operation == null || !input.isSupported());
        pasteInput.setDisable(!input.isSupported() || operation == null || isVoidType(operation.inputType()));
        runId = null;
        finished = false;
        refreshResult.setDisable(true);
        compareResult.setDisable(true);
        result.clear();

        if (pendingReuseValue != null) {
            if (operation != null) {
                JsonNode queued = pendingReuseValue;
                pendingReuseValue = null;
                applyReusedValue(queued);
            } else {
                showPendingReuseBanner();
            }
        } else {
            reuseBar.setVisible(false);
        }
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
            if (pendingReuseValue != null) {
                if (activeOperation != null) {
                    JsonNode queued = pendingReuseValue;
                    pendingReuseValue = null;
                    applyReusedValue(queued);
                } else {
                    showPendingReuseBanner();
                    status.setText("Operations loaded. Select an Operation to apply the reused value.");
                }
            }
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

    /**
     * Reuses an output or sub-value in the Playground, queuing across cold-start discovery
     * or matching against the active Operation's input type or compatible fields.
     */
    public void reuseValue(JsonNode value) {
        workspace.getSelectionModel().selectFirst();
        if (value == null) {
            status.setText("No value selected to reuse.");
            return;
        }
        if (activeOperation == null) {
            choosingValue = null;
            pendingReuseValue = value;
            showPendingReuseBanner();
            status.setText(loaded
                ? "Select an Operation to apply the reused value."
                : "Loading Operations — select an Operation to apply the reused value.");
            if (!loadingOperations && !loaded) {
                refresh();
            }
            return;
        }
        clearReuseBanner();
        applyReusedValue(value);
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

        clearReuseBanner();
        if ((recorded.input() == null || recorded.input().isNull()) && !isVoidType(operation.inputType())) {
            selectOperationInList(operation);
            savedInputs.remove(operation.inputType());
            input.show(operation.inputType(), operation);
            status.setText("This Run recorded no input (null) for " + displayTitle(operation)
                + ". Enter input values before running.");
            return;
        }

        try {
            var draft = OperationInput.recordedDraft(operation.inputType(), recorded.input());
            selectOperationInList(operation);
            applyDraft(operation, draft);
            status.setText("Recorded input loaded. Edit it or run the Operation.");
        } catch (IllegalArgumentException failure) {
            status.setText("Could not reuse this input: " + failure.getMessage());
        }
    }

    private void selectOperationInList(OperationDTO operation) {
        search.clear();
        familyFilter.setValue(null);
        operations.getSelectionModel().select(operation);
        operations.scrollTo(operation);
    }

    private void applyReusedValue(JsonNode value) {
        if (activeOperation == null || value == null) {
            return;
        }
        TypeDTO targetType = activeOperation.inputType();
        if (isVoidType(targetType)) {
            keepPending(value);
            status.setText(displayTitle(activeOperation) + " takes no input (Void). Select another Operation to reuse this value.");
            return;
        }
        if (!input.isSupported()) {
            keepPending(value);
            status.setText(displayTitle(activeOperation) + " input cannot be edited in Playground.");
            return;
        }

        if (!value.isNull()) {
            try {
                Object wholeDraft = OperationInput.recordedDraft(targetType, value);
                applyDraft(activeOperation, wholeDraft);
                clearReuseBanner();
                status.setText("Reused value applied to " + displayTitle(activeOperation) + ".");
                return;
            } catch (IllegalArgumentException ignored) {
                // Fall through to check element append (for top-level lists) or compatible fields.
            }

            if (targetType.elementType() != null) {
                try {
                    Object elementDraft = OperationInput.recordedDraft(targetType.elementType(), value);
                    Object current = input.captureDraft();
                    var list = current instanceof List<?> existing
                        ? new ArrayList<Object>(existing)
                        : new ArrayList<Object>();
                    list.add(elementDraft);
                    input.restoreDraft(list);
                    savedInputs.put(targetType, input.captureDraft());
                    clearReuseBanner();
                    status.setText("Appended reused value to " + displayTitle(activeOperation) + " list.");
                    return;
                } catch (IllegalArgumentException ignored) {
                    // Incompatible element type.
                }
            }
        }

        List<ReuseTarget> matches = findCompatibleFields(targetType, value);
        if (matches.isEmpty()) {
            keepPending(value);
            status.setText("Cannot reuse " + describeJsonKind(value) + " into "
                + displayTitle(activeOperation) + " (" + ClassNames.display(targetType.name())
                + "): no compatible input or field.");
            return;
        }

        if (matches.size() == 1) {
            applyFieldTarget(matches.getFirst());
            clearReuseBanner();
            return;
        }

        choosingValue = value;
        pendingReuseValue = null;
        reuseTargetBox.getItems().setAll(matches);
        reuseTargetBox.getSelectionModel().selectFirst();
        reuseTargetBox.setVisible(true);
        reuseMessage.setText("Multiple fields in " + displayTitle(activeOperation)
            + " accept this " + describeJsonKind(value) + ". Choose where to apply it:");
        applyReuse.setText("Apply");
        applyReuse.setDisable(false);
        reuseBar.setVisible(true);
        status.setText("Choose a target field for the reused value.");
    }

    private List<ReuseTarget> findCompatibleFields(TypeDTO recordType, JsonNode value) {
        if (recordType == null || recordType.fields() == null) {
            return List.of();
        }
        var matches = new ArrayList<ReuseTarget>();
        for (var field : recordType.fields()) {
            TypeDTO fieldType = field.type();
            if (isVoidType(fieldType)) {
                continue;
            }
            try {
                Object fieldDraft = OperationInput.recordedDraft(fieldType, value);
                matches.add(new ReuseTarget(field, false, fieldDraft));
            } catch (IllegalArgumentException ignored) {
                // Direct assignment not compatible; check element append if collection.
            }
            if (fieldType.elementType() != null && !value.isNull()) {
                try {
                    Object elementDraft = OperationInput.recordedDraft(fieldType.elementType(), value);
                    matches.add(new ReuseTarget(field, true, elementDraft));
                } catch (IllegalArgumentException ignored) {
                    // Element append not compatible.
                }
            }
        }
        return matches;
    }

    private void applyFieldTarget(ReuseTarget target) {
        if (activeOperation == null || target == null) {
            return;
        }
        Object current = input.captureDraft();
        var updated = new LinkedHashMap<String, Object>();
        if (current instanceof Map<?, ?> currentMap) {
            for (var entry : currentMap.entrySet()) {
                if (entry.getKey() instanceof String key) {
                    updated.put(key, entry.getValue());
                }
            }
        }
        String fieldName = target.field().name();
        if (target.appendElement()) {
            Object existing = updated.get(fieldName);
            var list = existing instanceof List<?> existingList
                ? new ArrayList<Object>(existingList)
                : new ArrayList<Object>();
            list.add(target.draftValue());
            updated.put(fieldName, list);
        } else {
            updated.put(fieldName, target.draftValue());
        }
        input.restoreDraft(updated);
        savedInputs.put(activeOperation.inputType(), input.captureDraft());
        status.setText((target.appendElement() ? "Appended reused value to '" : "Applied reused value to '")
            + fieldName + "'.");
    }

    private void applyReuseAction() {
        if (choosingValue != null) {
            var target = reuseTargetBox.getValue();
            if (target == null) {
                return;
            }
            applyFieldTarget(target);
            clearReuseBanner();
        } else if (pendingReuseValue != null && activeOperation != null) {
            JsonNode queued = pendingReuseValue;
            pendingReuseValue = null;
            applyReusedValue(queued);
        }
    }

    private void keepPending(JsonNode value) {
        choosingValue = null;
        reuseTargetBox.getItems().clear();
        reuseTargetBox.setVisible(false);
        pendingReuseValue = value;
        showPendingReuseBanner();
    }

    private void showPendingReuseBanner() {
        if (pendingReuseValue == null) {
            reuseBar.setVisible(false);
            return;
        }
        reuseTargetBox.setVisible(false);
        if (activeOperation == null) {
            reuseMessage.setText("Reused value ready (" + describeJsonKind(pendingReuseValue)
                + ") — select an Operation to apply it.");
        } else {
            reuseMessage.setText("Reused value (" + describeJsonKind(pendingReuseValue)
                + ") is not compatible with " + displayTitle(activeOperation)
                + ". Select another Operation or Dismiss.");
        }
        applyReuse.setText("Apply reused value");
        applyReuse.setDisable(activeOperation == null);
        reuseBar.setVisible(true);
    }

    private void clearReuseBanner() {
        pendingReuseValue = null;
        choosingValue = null;
        reuseTargetBox.getItems().clear();
        reuseTargetBox.setVisible(false);
        reuseBar.setVisible(false);
    }

    private static String displayTitle(OperationDTO operation) {
        return operation.title() != null && !operation.title().isBlank()
            ? operation.title()
            : ClassNames.display(operation.className());
    }

    private static boolean isVoidType(TypeDTO type) {
        return type != null && ("void".equals(type.name()) || "java.lang.Void".equals(type.name()));
    }

    private static String describeJsonKind(JsonNode value) {
        if (value == null || value.isNull()) {
            return "null";
        }
        if (value.isString()) {
            return "text";
        }
        if (value.isNumber()) {
            return "number";
        }
        if (value.isBoolean()) {
            return "boolean";
        }
        if (value.isArray()) {
            return "list (" + value.size() + " item" + (value.size() == 1 ? "" : "s") + ")";
        }
        if (value.isObject()) {
            return "object (" + value.size() + " field" + (value.size() == 1 ? "" : "s") + ")";
        }
        return "value";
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
            applyDraft(activeOperation, draft);
            status.setText("Input pasted.");
        } catch (IllegalArgumentException | JacksonException failure) {
            status.setText("Could not paste this input: " + failure.getMessage());
        }
    }

    private void applyDraft(OperationDTO operation, Object draft) {
        input.show(operation.inputType(), operation);
        input.restoreDraft(draft);
        savedInputs.put(operation.inputType(), input.captureDraft());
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
