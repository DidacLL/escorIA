package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.FieldDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.TypeDTO;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.util.Duration;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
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

    private record Catalog(List<OperationDTO> operations, Set<String> routineClasses, long generation) {}

    private record CategoryNode(String label, int count, boolean advanced) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern CONFIG_FILE_PATTERN =
        Pattern.compile("configuration[\\\\/]([A-Za-z0-9._-]+\\.(?:properties|json))", Pattern.CASE_INSENSITIVE);

    private final DashboardOrganization organization;
    private final TreeItem<Object> catalogRoot = new TreeItem<>("root");
    private final TreeView<Object> catalogTree = new TreeView<>(catalogRoot);
    private final List<OperationDTO> discovered = new ArrayList<>();
    private final Map<String, TreeItem<Object>> treeItemsByClass = new HashMap<>();
    private final ComboBox<String> familyFilter = new ComboBox<>();
    private final TextField search = new TextField();

    private final Label title = new Label("Select an Operation");
    private final MenuButton organizeMenu = new MenuButton("Organize");
    private final Label description = new Label();
    private final Label inputDescription = new Label();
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
    private final RunLabels labels;
    private final RunDetails result;
    private final Button stopRun = new Button("Stop Run");
    private final Button refreshResult = new Button("Refresh result");
    private final Button compareResult = new Button("Compare");
    private final Button openConfigButton = new Button("Open configuration…");

    private final VBox reuseBar = new VBox(6);
    private final Label reuseMessage = new Label();
    private final ComboBox<ReuseTarget> reuseTargetBox = new ComboBox<>();
    private final Button applyReuse = new Button("Apply");
    private final Button dismissReuse = new Button("Dismiss");

    private final Button operationDocumentation =
        new Button("Operation documentation");

    private final RunComparison comparison;
    private final TabPane workspace;
    private final Tab comparisonTab;

    private final Map<TypeDTO, Object> savedInputs = new HashMap<>();
    private Set<String> authoredRoutines = Set.of();
    private OperationDTO activeOperation;

    private UUID runId;
    private boolean loaded;
    private boolean loadingOperations;
    private long catalogGeneration = -1;
    private long lastCatalogAttempt;
    private String pendingSelectOperation;
    private Consumer<String> onOpenConfigFile;
    private String suggestedConfigFile;
    private RunDTO pendingInput;
    private JsonNode pendingReuseValue;
    private JsonNode choosingValue;
    private boolean observing;
    private boolean loadingResult;
    private boolean finished;
    private boolean rebuildingTree;
    private boolean submittingRun;

    private final Timeline resultTimer = new Timeline(
        new KeyFrame(Duration.millis(250), event -> {
            if (observing) {
                if (!finished) refreshResult();
                if ((!loaded || catalogGeneration != CoreRequest.connectionGeneration())
                    && System.nanoTime() - lastCatalogAttempt > java.util.concurrent.TimeUnit.SECONDS.toNanos(2)) {
                    refresh();
                }
            }
        })
    );

    public PlaygroundView() {
        this(new DashboardOrganization());
    }

    PlaygroundView(DashboardOrganization organization) {
        this.organization = organization == null ? new DashboardOrganization() : organization;
        this.labels = new RunLabels(this.organization);
        this.result = new RunDetails(this.labels);
        this.comparison = new RunComparison(this::reuseInput, this.organization);
        this.organization.addListener(() -> {
            catalogTree.refresh();
            if (activeOperation != null) {
                title.setText(displayTitle(activeOperation));
            }
            rebuildOrganizeMenu();
        });

        var css = PlaygroundView.class.getResource("direct-use.css");
        if (css != null) {
            getStylesheets().add(css.toExternalForm());
        }

        catalogTree.setShowRoot(false);

        organizeMenu.setMinWidth(Region.USE_PREF_SIZE);
        organizeMenu.setDisable(true);

        openConfigButton.setMinWidth(Region.USE_PREF_SIZE);
        openConfigButton.setVisible(false);
        openConfigButton.setManaged(false);
        openConfigButton.setOnAction(e -> {
            if (onOpenConfigFile != null && suggestedConfigFile != null) {
                onOpenConfigFile.accept(suggestedConfigFile);
            }
        });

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

        catalogTree.setCellFactory(view -> new TreeCell<>() {
            @Override
            protected void updateItem(Object item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                    return;
                }
                if (item instanceof CategoryNode category) {
                    var label = new Label(category.label() + " (" + category.count() + ")");
                    label.getStyleClass().add("dashboard-group-header");
                    label.setStyle(category.advanced()
                        ? "-fx-font-weight: 600; -fx-opacity: 0.78;"
                        : "-fx-font-weight: 700;");
                    setText(null);
                    setGraphic(label);
                    setTooltip(new Tooltip(category.advanced()
                        ? "Low-level algorithmic building blocks, fitters, and prepared-index steps."
                        : category.label()));
                    return;
                }
                if (item instanceof OperationDTO operation) {
                    String prefix = organization.isShortcut(operation.className()) ? "★ " : "";
                    var titleLabel = new Label(prefix + displayTitle(operation));
                    titleLabel.setStyle("-fx-font-weight: 600;");

                    String desc = operation.description() != null && !operation.description().isBlank()
                        ? firstSentence(operation.description())
                        : ClassNames.display(operation.className());
                    var subLabel = new Label(desc);
                    subLabel.getStyleClass().add("dashboard-muted");
                    subLabel.setMaxWidth(Double.MAX_VALUE);

                    var box = new VBox(1, titleLabel, subLabel);
                    box.setPadding(new Insets(2, 0, 2, 0));
                    box.setMinWidth(0);
                    box.prefWidthProperty().bind(view.widthProperty().subtract(56));
                    box.setMaxWidth(Double.MAX_VALUE);

                    setText(null);
                    setGraphic(box);
                    String tip = operation.description() != null && !operation.description().isBlank()
                        ? operation.description() + "\n(" + operation.className() + ")"
                        : operation.className();
                    setTooltip(new Tooltip(tip));
                }
            }
        });
        run.getStyleClass().add("primary-action");

        catalogTree.getSelectionModel()
            .selectedItemProperty()
            .addListener((observable, previous, selectedItem) -> {
                if (rebuildingTree) return;
                if (selectedItem != null && selectedItem.getValue() instanceof OperationDTO op) {
                    showOperation(op);
                }
            });

        var refresh = new Button("↻");
        refresh.setTooltip(new Tooltip("Refresh discovered Operations"));
        refresh.setMinWidth(Region.USE_PREF_SIZE);
        refresh.setOnAction(event -> refresh(true));

        var documentation = new Button("Docs");
        documentation.setTooltip(new Tooltip("Open Javadoc documentation"));
        documentation.setMinWidth(Region.USE_PREF_SIZE);
        documentation.setOnAction(event -> openDocumentation(null));
        operationDocumentation.setMinWidth(Region.USE_PREF_SIZE);
        operationDocumentation.setDisable(true);
        operationDocumentation.setOnAction(event -> {
            if (activeOperation != null) {
                openDocumentation(activeOperation.className());
            }
        });

        HBox.setHgrow(search, Priority.ALWAYS);
        var searchRow = new HBox(6, search, refresh, documentation);
        searchRow.setAlignment(Pos.CENTER_LEFT);
        var filterRow = new HBox(6, familyFilter, clearFamily);
        filterRow.setAlignment(Pos.CENTER_LEFT);

        var discovery = new BorderPane();
        discovery.setMinWidth(0);
        discovery.setMinHeight(0);
        var discoveryTop = new VBox(6, searchRow, filterRow);
        discoveryTop.setPadding(new Insets(0, 0, 6, 0));
        discovery.setTop(discoveryTop);
        discovery.setCenter(catalogTree);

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

        stopRun.setMinWidth(Region.USE_PREF_SIZE);
        stopRun.setDisable(true);
        stopRun.setTooltip(new Tooltip("Interrupt the active Run without affecting unrelated Runs."));
        stopRun.setOnAction(event -> stopActiveRun());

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

        inputDescription.setWrapText(true);
        inputDescription.getStyleClass().add("dashboard-muted");
        inputDescription.managedProperty().bind(inputDescription.visibleProperty());
        inputDescription.setVisible(false);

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

        var toggleCatalog = new Button("☰ List");
        toggleCatalog.setMinWidth(Region.USE_PREF_SIZE);
        toggleCatalog.setTooltip(new Tooltip("Show or hide the Operations list"));

        var titleBar = new HBox(8, toggleCatalog, title, organizeMenu);
        titleBar.setAlignment(Pos.CENTER_LEFT);

        var inputActions = new FlowPane(6, 4, run, pasteInput, clearInput);
        inputActions.setAlignment(Pos.CENTER_LEFT);

        var headerBox = new VBox(6, titleBar, description, inputActions, reuseBar);
        headerBox.setPadding(new Insets(8, 10, 6, 10));

        inputHeader.setStyle("-fx-font-weight: bold;");
        inputHeader.managedProperty().bind(inputHeader.visibleProperty());
        inputHeader.setVisible(false);

        var details = new VBox(8, contractDetails, inputHeader, inputDescription, input);
        details.setPadding(new Insets(4, 8, 8, 8));

        var scroll = new ScrollPane(details);
        scroll.setFitToWidth(true);
        scroll.setMinWidth(0);
        scroll.setMinHeight(0);

        var form = new BorderPane(scroll);
        form.setMinHeight(0);
        form.setTop(headerBox);

        var resultActions = new FlowPane(8, 6, stopRun, refreshResult, compareResult, openConfigButton);
        resultActions.setPadding(new Insets(6, 8, 6, 8));
        var results = new BorderPane(result);
        results.setMinHeight(0);
        results.setTop(resultActions);

        var execution = new SplitPane(form, results);
        execution.setOrientation(Orientation.HORIZONTAL);
        execution.setDividerPositions(0.48);
        execution.setMinWidth(0);
        var split = new SplitPane(discovery, execution);
        split.setDividerPositions(0.26);
        toggleCatalog.setOnAction(event -> {
            if (split.getItems().contains(discovery)) {
                split.getItems().remove(discovery);
            } else {
                split.getItems().add(0, discovery);
                split.setDividerPositions(0.26);
            }
        });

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

    /** Selects the given Operation/Routine in Playground, loading discovery if needed. */
    public void selectOperation(String opClass) {
        if (opClass == null || opClass.isBlank()) return;
        workspace.getSelectionModel().selectFirst();
        familyFilter.setValue(null);
        search.clear();
        for (OperationDTO op : discovered) {
            if (opClass.equals(op.className())) {
                selectOperationInList(op);
                pendingSelectOperation = null;
                return;
            }
        }
        pendingSelectOperation = opClass;
        refresh();
    }

    void setOnOpenConfigFile(Consumer<String> handler) {
        this.onOpenConfigFile = handler;
        updateConfigRecoveryButton(suggestedConfigFile);
    }

    private void rebuildOrganizeMenu() {
        organizeMenu.getItems().clear();
        if (activeOperation == null) {
            organizeMenu.setDisable(true);
            return;
        }
        organizeMenu.setDisable(false);
        String opClass = activeOperation.className();
        boolean shortcut = organization.isShortcut(opClass);

        var toggleShortcut = new MenuItem(shortcut ? "Remove from Home shortcuts" : "Add to Home shortcuts");
        toggleShortcut.setOnAction(e -> changeOrganization(() -> organization.toggleShortcut(opClass)));

        var renameItem = new MenuItem("Rename display title…");
        renameItem.setOnAction(e -> promptRename(activeOperation));

        organizeMenu.getItems().addAll(toggleShortcut, renameItem, new SeparatorMenuItem());

        for (String listName : organization.listNames()) {
            var addToExisting = new MenuItem("Add to list \"" + listName + "\"");
            addToExisting.setOnAction(e -> changeOrganization(() -> organization.addToList(listName, opClass)));
            organizeMenu.getItems().add(addToExisting);
        }

        var newListItem = new MenuItem("Add to new favorite list…");
        newListItem.setOnAction(e -> promptAddToNewList(opClass));
        organizeMenu.getItems().add(newListItem);
    }

    private void promptRename(OperationDTO op) {
        var dialog = new TextInputDialog(displayTitle(op));
        dialog.setTitle("Rename display title");
        dialog.setHeaderText("Display title for " + ClassNames.display(op.className()));
        dialog.setContentText("New title (leave blank to restore default):");
        if (getScene() != null) dialog.initOwner(getScene().getWindow());
        dialog.showAndWait().ifPresent(newTitle -> changeOrganization(() -> organization.setCustomName(op.className(), newTitle)));
    }

    private void promptAddToNewList(String opClass) {
        var dialog = new TextInputDialog();
        dialog.setTitle("New favorite list");
        dialog.setHeaderText("Add " + organization.displayName(opClass, null) + " to a Home list");
        dialog.setContentText("List name:");
        if (getScene() != null) dialog.initOwner(getScene().getWindow());
        dialog.showAndWait().ifPresent(name -> {
            if (!name.isBlank()) changeOrganization(() -> organization.addToList(name.strip(), opClass));
        });
    }

    private void changeOrganization(Runnable change) {
        try {
            change.run();
        } catch (java.io.UncheckedIOException failure) {
            var alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR,
                failure.getMessage());
            if (getScene() != null) alert.initOwner(getScene().getWindow());
            alert.show();
        }
    }

    private void updateConfigRecoveryButton(String fileName) {
        suggestedConfigFile = fileName;
        boolean show = onOpenConfigFile != null && fileName != null && !fileName.isBlank();
        openConfigButton.setText(show ? "Open " + fileName + " in Configuration" : "Open configuration…");
        openConfigButton.setVisible(show);
        openConfigButton.setManaged(show);
    }

    static String extractConfigFileName(String exceptionText) {
        if (exceptionText == null || exceptionText.isBlank()) return null;
        Matcher matcher = CONFIG_FILE_PATTERN.matcher(exceptionText);
        return matcher.find() ? matcher.group(1) : null;
    }

    private String groupName(OperationDTO operation) {
        if (authoredRoutines.contains(operation.className())) {
            return "My Routines";
        }
        if (operation.category() != null && !operation.category().isBlank()) {
            return operation.category().strip();
        }
        if (operation.families() != null && !operation.families().isEmpty()) {
            return OperationInput.humanizeFieldName(ClassNames.display(operation.families().getFirst()));
        }
        return "General";
    }

    private static String firstSentence(String text) {
        String single = text.replaceAll("\\s+", " ").strip();
        int dot = single.indexOf('.');
        if (dot > 0 && dot < 90) {
            return single.substring(0, dot + 1);
        }
        return single.length() > 80 ? single.substring(0, 77) + "…" : single;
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
                setText(empty || item == null ? null : OperationInput.humanizeFieldName(ClassNames.display(item)));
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
        String inDesc = operation != null && operation.inputType() != null && operation.inputType().description() != null
            ? operation.inputType().description().strip() : "";
        inputDescription.setText(inDesc);
        inputDescription.setVisible(operation != null && !inDesc.isBlank());

        input.show(operation == null ? null : operation.inputType());
        if (operation != null && savedInputs.containsKey(operation.inputType())) {
            input.restoreDraft(savedInputs.get(operation.inputType()));
        }

        operationDocumentation.setDisable(operation == null);
        rebuildOrganizeMenu();
        updateConfigRecoveryButton(null);
        run.setDisable(!input.isSupported());
        clearInput.setDisable(operation == null || !input.isSupported());
        pasteInput.setDisable(!input.isSupported() || operation == null || isVoidType(operation.inputType()));
        runId = null;
        finished = false;
        stopRun.setDisable(true);
        refreshResult.setDisable(true);
        compareResult.setDisable(true);
        result.clear();
        if (operation != null) {
            result.showMessage("Run this Operation to see its result here.");
        }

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
        boolean filtering = !query.isEmpty() || family != null;

        var primaryByGroup = new LinkedHashMap<String, List<OperationDTO>>();
        var advancedOps = new ArrayList<OperationDTO>();

        for (OperationDTO op : discovered) {
            boolean matches = (family == null || op.families().contains(family))
                && (query.isEmpty()
                    || op.className().toLowerCase(Locale.ROOT).contains(query)
                    || displayTitle(op).toLowerCase(Locale.ROOT).contains(query)
                    || (op.title() != null && op.title().toLowerCase(Locale.ROOT).contains(query))
                    || (op.description() != null && op.description().toLowerCase(Locale.ROOT).contains(query))
                    || (op.category() != null && op.category().toLowerCase(Locale.ROOT).contains(query)));
            if (!matches) continue;

            if (op.advanced() && !authoredRoutines.contains(op.className())) {
                advancedOps.add(op);
            } else {
                primaryByGroup.computeIfAbsent(groupName(op), ignored -> new ArrayList<>()).add(op);
            }
        }

        String previouslySelectedClass = activeOperation == null ? null : activeOperation.className();
        catalogRoot.getChildren().clear();
        treeItemsByClass.clear();

        for (var entry : primaryByGroup.entrySet()) {
            var groupItem = new TreeItem<Object>(new CategoryNode(entry.getKey(), entry.getValue().size(), false));
            groupItem.setExpanded(true);
            for (OperationDTO op : entry.getValue()) {
                var leaf = new TreeItem<Object>(op);
                groupItem.getChildren().add(leaf);
                treeItemsByClass.put(op.className(), leaf);
            }
            catalogRoot.getChildren().add(groupItem);
        }

        if (!advancedOps.isEmpty()) {
            var advItem = new TreeItem<Object>(new CategoryNode("Advanced & building blocks", advancedOps.size(), true));
            advItem.setExpanded(filtering);
            for (OperationDTO op : advancedOps) {
                var leaf = new TreeItem<Object>(op);
                advItem.getChildren().add(leaf);
                treeItemsByClass.put(op.className(), leaf);
            }
            catalogRoot.getChildren().add(advItem);
        }

        if (previouslySelectedClass != null && treeItemsByClass.containsKey(previouslySelectedClass)) {
            TreeItem<Object> item = treeItemsByClass.get(previouslySelectedClass);
            if (item.getParent() != null && filtering) {
                item.getParent().setExpanded(true);
            }
            rebuildingTree = true;
            try {
                catalogTree.getSelectionModel().select(item);
            } finally {
                rebuildingTree = false;
            }
        }
    }

    private void refresh() {
        refresh(false);
    }

    private void refresh(boolean userInitiated) {
        if (loadingOperations) return;
        loadingOperations = true;
        lastCatalogAttempt = System.nanoTime();
        var task = CoreRequest.createInspection(client -> {
            List<OperationDTO> ops = client.getOperations();
            Set<String> routines = client.getRoutines().stream()
                .map(RoutineSource::className)
                .filter(name -> name != null && !name.isBlank())
                .collect(Collectors.toSet());
            return new Catalog(ops, routines, CoreRequest.connectionGeneration());
        });

        boolean disabledForLoad = !loaded && userInitiated;
        if (!loaded) {
            if (disabledForLoad) setDisable(true);
            status.setText("Loading Operations...");
        }

        task.setOnSucceeded(event -> {
            loadingOperations = false;
            Catalog catalog = task.getValue();
            catalogGeneration = catalog.generation();
            boolean routinesChanged = !catalog.routineClasses().equals(authoredRoutines);
            authoredRoutines = catalog.routineClasses();
            var found = catalog.operations().stream()
                .sorted(Comparator
                    .comparing((OperationDTO op) -> "My Routines".equals(groupName(op)) ? 0
                        : "Standalone Operations".equals(groupName(op)) ? 2 : 1)
                    .thenComparing(this::groupName, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(this::displayTitle, String.CASE_INSENSITIVE_ORDER))
                .toList();
            labels.update(found);
            if (!loaded || routinesChanged || !found.equals(discovered)) {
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

                discovered.clear();
                discovered.addAll(found);
                filterOperations();
            }
            loaded = true;
            if (disabledForLoad && !submittingRun) setDisable(false);
            status.setText("");
            if (pendingSelectOperation != null) {
                String target = pendingSelectOperation;
                pendingSelectOperation = null;
                OperationDTO foundTarget = discovered.stream()
                    .filter(op -> target.equals(op.className()))
                    .findFirst().orElse(null);
                if (foundTarget != null) {
                    selectOperationInList(foundTarget);
                } else {
                    status.setText("Operation is not currently loaded in Core: " + ClassNames.display(target)
                        + ". Restart Core if it was just compiled.");
                }
            }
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
            if (disabledForLoad && !submittingRun) setDisable(false);
            status.setText("Core is not reachable. Start Core from Home to discover Operations.");
        });

        CoreRequest.execute(task);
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
            input.show(operation.inputType());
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
        TreeItem<Object> item = treeItemsByClass.get(operation.className());
        if (item != null) {
            if (item.getParent() != null) {
                item.getParent().setExpanded(true);
            }
            rebuildingTree = true;
            try {
                catalogTree.getSelectionModel().select(item);
            } finally {
                rebuildingTree = false;
            }
            int row = catalogTree.getRow(item);
            if (row >= 0) {
                catalogTree.scrollTo(row);
            }
        }
        showOperation(operation);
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

    private String displayTitle(OperationDTO operation) {
        return organization.displayName(operation.className(), operation.title());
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
        input.show(operation.inputType());
        input.restoreDraft(draft);
        savedInputs.put(operation.inputType(), input.captureDraft());
    }

    private void execute() {
        var operation = activeOperation;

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

        submittingRun = true;
        setDisable(true);
        status.setText("Submitting Run...");

        task.setOnSucceeded(event -> {
            submittingRun = false;
            runId = task.getValue();
            finished = false;
            updateConfigRecoveryButton(null);
            result.showMessage("Run submitted");

            stopRun.setDisable(false);
            refreshResult.setDisable(false);
            compareResult.setDisable(false);
            setDisable(false);

            refreshResult();
        });

        task.setOnFailed(event -> {
            submittingRun = false;
            setDisable(false);
            status.setText("Could not submit Run: " + task.getException().getMessage());
        });

        CoreRequest.execute(task);
    }

    private void refreshResult() {
        if (runId == null || loadingResult) {
            return;
        }

        var id = runId;
        var task = CoreRequest.createInspection(client -> client.getRun(id));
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
                finished = true;
                stopRun.setDisable(true);
            } else {
                result.show(recorded);
                finished = recorded.finishedAt() != null;
                stopRun.setDisable(finished);
                updateConfigRecoveryButton(extractConfigFileName(recorded.exception()));
            }

            status.setText("");
        });

        task.setOnFailed(event -> {
            loadingResult = false;
            if (id.equals(runId)) {
                status.setText("Could not refresh Run result: " + task.getException().getMessage());
            }
        });

        CoreRequest.execute(task);
    }

    private void stopActiveRun() {
        UUID id = runId;
        if (id == null || finished) return;
        stopRun.setDisable(true);
        var task = CoreRequest.create(client -> client.stopRun(id));
        task.setOnSucceeded(event -> {
            status.setText(task.getValue() ? "Stop requested for Run " + id : "Run " + id + " is no longer running.");
            refreshResult();
        });
        task.setOnFailed(event -> {
            status.setText("Could not stop Run: " + task.getException().getMessage());
            stopRun.setDisable(finished);
        });
        CoreRequest.execute(task);
    }
}
