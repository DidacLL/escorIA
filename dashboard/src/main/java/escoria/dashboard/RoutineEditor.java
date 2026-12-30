package escoria.dashboard;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import javax.lang.model.SourceVersion;

import escoria.protocol.FamilyDTO;
import escoria.protocol.FieldDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.RoutineSource;
import escoria.protocol.TypeDTO;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.fxmisc.flowless.VirtualizedScrollPane;

public class RoutineEditor extends BorderPane {

    private record LoadedData(
        List<FamilyDTO> families,
        List<OperationDTO> operations,
        List<RoutineSource> routines
    ) {}

    private record BuiltInCategory(String label, int count, boolean advanced) {}

    private static final RoutineSource EMPTY = new RoutineSource(
        "", "", "", null, "String", "String", false, List.of(), List.of(), ""
    );

    private static final String BODY_PLACEHOLDER = """
        // Write plain Java — no extra boilerplate needed.
        //
        //   • Use Toolkit static helpers directly (e.g. DesktopText, Documents, TextProcessing)
        //   • Read text passed in via `input` (or switch to "No input" above for standalone automations)
        //   • Click "Template" for ready plain-Java examples, or pick any Built-in tool on the left
        //   • Finish with `return ...;` to return a result""";

    private final List<RoutineSource> allRoutines = new ArrayList<>();
    private final List<OperationDTO> allBuiltIns = new ArrayList<>();
    private final javafx.collections.ObservableList<RoutineSource> routineItems = FXCollections.observableArrayList();
    private final FilteredList<RoutineSource> filteredRoutines = new FilteredList<>(routineItems, r -> true);
    private final TextField routineFilter = new TextField();
    private final ListView<RoutineSource> routines = new ListView<>(filteredRoutines);
    private final TreeItem<Object> builtInRoot = new TreeItem<>("root");
    private final TreeView<Object> builtIns = new TreeView<>(builtInRoot);
    private final BorderPane rightHost = new BorderPane();
    private final ComboBox<String> signaturePreset = new ComboBox<>();
    private boolean syncingPreset;
    private VBox editorWorkspace;
    private OperationDTO inspectedBuiltIn;

    private final TextField className = new TextField();
    private final TextField title = new TextField();
    private final TextField description = new TextField();
    private final ComboBox<FamilyDTO> family = new ComboBox<>();
    private final ComboBox<String> inputType = new ComboBox<>();
    private final ComboBox<String> outputType = new ComboBox<>();
    private TitledPane advancedPane;
    private final CheckBox resumable = new CheckBox();

    private final ComboBox<OperationDTO> operationPicker = new ComboBox<>();
    private final TextArea imports = new TextArea();
    private final TextArea sharedOperations = new TextArea();
    private final TextArea inputFields = new TextArea();

    private final Label syntaxStatus = new Label();
    private final Label sigHint = new Label();
    private final RoutineCodeArea body = new RoutineCodeArea(
        this::editorSuggestions,
        this::titleEntries,
        this::addEditorImport,
        syntaxStatus,
        resumable::isSelected,
        RoutineCodeArea.DEFAULT_TITLE_SHORTCUT
    );
    private final TextArea contract = new TextArea();
    private final TextArea diagnostics = new TextArea();
    private final TabPane bottomTabs = new TabPane();
    private final Tab diagnosticsTab;
    private final Tab contractTab;
    private final Tab toolkitTab;
    private ToolkitJavadocIndex toolkitIndex;
    private Label toolkitTitleLabel;
    private TextArea toolkitMembersArea;
    private Button toolkitImportButton;
    private Label toolkitWarningLabel;
    private final TextField toolkitFilter = new TextField();
    private final javafx.collections.ObservableList<ToolkitJavadocIndex.ToolkitType> toolkitItems = FXCollections.observableArrayList();
    private final FilteredList<ToolkitJavadocIndex.ToolkitType> filteredToolkit = new FilteredList<>(toolkitItems, entry -> true);
    private final ListView<ToolkitJavadocIndex.ToolkitType> toolkitList = new ListView<>(filteredToolkit);

    private final Label editState = new Label();
    private final Button openInPlayground = new Button("Open in Playground");
    private final Button restartCoreBtn = new Button("Restart Core to load");
    private final Button delete = new Button("Delete");
    private Consumer<String> onOpenInPlayground;
    private Runnable onRestartCore;
    private final KeyBindings keyBindings;
    private RoutineSource baseline = EMPTY;
    private RoutineSource activeSource;
    private boolean changingSelection;
    private boolean customClassName;
    private boolean updatingClassName;
    private boolean requestInFlight;
    private boolean loaded;
    private long loadedGeneration = -1;

    public RoutineEditor() {
        this(new KeyBindings());
    }

    RoutineEditor(KeyBindings keyBindings) {
        this(keyBindings, ToolkitJavadocIndex.EMPTY);
        loadToolkitIndexAsync();
    }

    private void loadToolkitIndexAsync() {
        Thread.ofPlatform().daemon().name("dashboard-javadoc-index").start(() -> {
            ToolkitJavadocIndex index = ToolkitJavadocIndex.load();
            javafx.application.Platform.runLater(() -> applyToolkitIndex(index));
        });
    }

    private void applyToolkitIndex(ToolkitJavadocIndex index) {
        this.toolkitIndex = index == null ? ToolkitJavadocIndex.EMPTY : index;
        toolkitItems.setAll(this.toolkitIndex.topLevelTypes());
        if (toolkitWarningLabel != null) {
            boolean showWarning = !this.toolkitIndex.isEmpty() && !this.toolkitIndex.warning().isBlank();
            toolkitWarningLabel.setText(showWarning ? this.toolkitIndex.warning() : "");
            toolkitWarningLabel.setVisible(showWarning);
            toolkitWarningLabel.setManaged(showWarning);
        }
        if (toolkitList.getSelectionModel().getSelectedItem() == null) {
            if (!toolkitItems.isEmpty()) {
                toolkitList.getSelectionModel().selectFirst();
            } else if (toolkitTitleLabel != null && toolkitMembersArea != null && toolkitImportButton != null) {
                toolkitImportButton.setDisable(true);
                toolkitTitleLabel.setText("Toolkit index unavailable");
                toolkitMembersArea.setText(emptyToolkitMessage());
            }
        }
    }

    RoutineEditor(KeyBindings keyBindings, ToolkitJavadocIndex toolkitIndex) {
        this.keyBindings = keyBindings == null ? new KeyBindings() : keyBindings;
        this.toolkitIndex = toolkitIndex == null ? ToolkitJavadocIndex.EMPTY : toolkitIndex;
        this.toolkitItems.setAll(this.toolkitIndex.topLevelTypes());
        getStylesheets().add(RoutineEditor.class.getResource("routine-editor.css").toExternalForm());
        getStyleClass().add("routine-editor");

        applyShortcuts();
        this.keyBindings.addListener(this::applyShortcuts);
        body.setHeaderValidation(this::headerValidationError);
        body.setKnownClassNames(this::knownOperationClassNames);
        body.setCaretHintUpdater(this::updateParameterHint);
        body.setOnSave(this::save);

        // --- Sidebar ---
        routineFilter.setPromptText("Search all routines & tools…");
        routineFilter.textProperty().addListener((o, prev, value) -> {
            String needle = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
            filteredRoutines.setPredicate(src -> {
                if (needle.isEmpty()) return true;
                String t = src.title() == null ? "" : src.title().toLowerCase(Locale.ROOT);
                String c = src.className() == null ? "" : src.className().toLowerCase(Locale.ROOT);
                return t.contains(needle) || c.contains(needle);
            });
            rebuildBuiltInTree(needle);
        });

        var emptyMine = new Label("No custom Routines yet.\nClick + New Routine to write plain Java, or pick any built-in tool below.");
        emptyMine.setWrapText(true);
        emptyMine.setStyle("-fx-text-fill: #656d76; -fx-font-size: 11.5px; -fx-padding: 8;");
        routines.setPlaceholder(emptyMine);
        routines.setPrefHeight(150);
        routines.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(RoutineSource source, boolean empty) {
                super.updateItem(source, empty);
                if (empty || source == null) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                    return;
                }
                String displayTitle = source.title() != null && !source.title().isBlank()
                    ? source.title()
                    : ClassNames.display(source.className());
                var nameLabel = new Label(displayTitle);
                nameLabel.setStyle("-fx-font-weight: 600; -fx-font-size: 12.5px;");
                var classLabel = new Label(ClassNames.display(source.className()));
                classLabel.setStyle("-fx-text-fill: #656d76; -fx-font-size: 11px;");
                var cell = new VBox(1, nameLabel, classLabel);
                cell.setPadding(new Insets(2, 0, 2, 0));
                setText(null);
                setGraphic(cell);
                setTooltip(new Tooltip(source.className()));
            }
        });
        routines.getSelectionModel().selectedItemProperty().addListener(
            (observable, previous, source) -> {
                if (changingSelection) return;
                if (source != null) {
                    changingSelection = true;
                    try {
                        builtIns.getSelectionModel().clearSelection();
                    } finally {
                        changingSelection = false;
                    }
                    inspectedBuiltIn = null;
                    showEditorWorkspace();
                    if (source == activeSource) return;
                    restoreSelection();
                    beforeLeaving(() -> presentSource(source));
                }
            }
        );

        builtIns.setShowRoot(false);
        builtIns.setCellFactory(view -> new TreeCell<>() {
            @Override
            protected void updateItem(Object item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                    return;
                }
                if (item instanceof BuiltInCategory cat) {
                    var label = new Label(cat.label() + " (" + cat.count() + ")");
                    label.getStyleClass().add("dashboard-group-header");
                    label.setStyle(cat.advanced()
                        ? "-fx-font-weight: 600; -fx-opacity: 0.78;"
                        : "-fx-font-weight: 700;");
                    setText(null);
                    setGraphic(label);
                    setTooltip(new Tooltip(cat.label()));
                    return;
                }
                if (item instanceof OperationDTO op) {
                    String displayTitle = op.title() != null && !op.title().isBlank()
                        ? op.title()
                        : ClassNames.display(op.className());
                    var nameLabel = new Label(displayTitle);
                    nameLabel.setStyle("-fx-font-weight: 600; -fx-font-size: 12px;");
                    var kindLabel = new Label(isShippedRoutine(op) ? "Shipped Routine" : "Built-in Operation");
                    kindLabel.setStyle("-fx-text-fill: #656d76; -fx-font-size: 10.5px;");
                    var cell = new VBox(1, nameLabel, kindLabel);
                    cell.setPadding(new Insets(2, 0, 2, 0));
                    setText(null);
                    setGraphic(cell);
                    setTooltip(new Tooltip(op.className()));
                }
            }
        });
        builtIns.getSelectionModel().selectedItemProperty().addListener(
            (observable, previous, item) -> {
                if (changingSelection || item == null || !(item.getValue() instanceof OperationDTO op)) return;
                changingSelection = true;
                try {
                    routines.getSelectionModel().clearSelection();
                } finally {
                    changingSelection = false;
                }
                inspectedBuiltIn = op;
                showBuiltInInspector(op);
            }
        );

        var create = new Button("+ New Routine");
        create.setMinWidth(Region.USE_PREF_SIZE);
        create.setOnAction(event -> beforeLeaving(() -> {
            changingSelection = true;
            try {
                builtIns.getSelectionModel().clearSelection();
            } finally {
                changingSelection = false;
            }
            inspectedBuiltIn = null;
            showEditorWorkspace();
            presentSource(null);
        }));

        var refresh = new Button("Refresh");
        refresh.setMinWidth(Region.USE_PREF_SIZE);
        refresh.setOnAction(event -> refresh());

        var sidebarTitle = new Label("My Routines (editable)");
        sidebarTitle.getStyleClass().add("routine-heading");
        var builtInTitle = new Label("Built-in Routines & Operations");
        builtInTitle.getStyleClass().add("routine-heading");
        var builtInNote = new Label("Shipped with escorIA (read-only). Click any item to inspect, run in Playground, or compose.");
        builtInNote.setWrapText(true);
        builtInNote.setMinHeight(Region.USE_PREF_SIZE);
        builtInNote.setStyle("-fx-text-fill: #656d76; -fx-font-size: 11px;");

        var listButtons = new HBox(6, create, refresh);
        var sidebar = new VBox(
            7,
            sidebarTitle,
            listButtons,
            routineFilter,
            routines,
            builtInTitle,
            builtInNote,
            builtIns
        );
        sidebar.getStyleClass().add("routine-sidebar");
        sidebar.setMinWidth(220);
        VBox.setVgrow(builtIns, Priority.ALWAYS);

        // --- Compact header card ---
        title.setPromptText("e.g. Summarize notes");
        className.setPromptText("Auto-generated from Title");
        description.setPromptText("Brief description of what this Routine does");
        configureTypeCombo(inputType);
        configureTypeCombo(outputType);

        family.setCellFactory(view -> familyCell());
        family.setButtonCell(familyCell());
        family.setPromptText("Select a Family…");
        family.setMaxWidth(Double.MAX_VALUE);
        family.setMinWidth(0);
        HBox.setHgrow(family, Priority.ALWAYS);
        family.valueProperty().addListener((o, previous, selected) -> {
            if (selected != null) {
                setTypeText(inputType, selected.inputType());
                setTypeText(outputType, selected.outputType());
                setTextIfChanged(inputFields, "");
            }
            updateContract();
            updateAdvancedTitle();
            body.recheck();
        });
        inputType.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(
            () -> family.getValue() != null || !readLines(inputFields).isEmpty(),
            family.valueProperty(),
            inputFields.textProperty()
        ));
        inputFields.disableProperty().bind(family.valueProperty().isNotNull());
        outputType.disableProperty().bind(family.valueProperty().isNotNull());

        var clearFamily = new Button("Clear");
        clearFamily.setMinWidth(Region.USE_PREF_SIZE);
        clearFamily.setOnAction(event -> family.setValue(null));

        signaturePreset.getItems().setAll(
            "Text input → Text output",
            "No input (runs on hotkey/schedule) → Text output",
            "No input → No output (action only)",
            "Custom Java types / Family…"
        );
        signaturePreset.setMaxWidth(Double.MAX_VALUE);
        signaturePreset.setValue("Text input → Text output");
        signaturePreset.valueProperty().addListener((o, prev, chosen) -> {
            if (syncingPreset || chosen == null) return;
            switch (chosen) {
                case "Text input → Text output" -> {
                    family.setValue(null);
                    setTextIfChanged(inputFields, "");
                    setTypeText(inputType, "String");
                    setTypeText(outputType, "String");
                }
                case "No input (runs on hotkey/schedule) → Text output" -> {
                    family.setValue(null);
                    setTextIfChanged(inputFields, "");
                    setTypeText(inputType, "Void");
                    setTypeText(outputType, "String");
                }
                case "No input → No output (action only)" -> {
                    family.setValue(null);
                    setTextIfChanged(inputFields, "");
                    setTypeText(inputType, "Void");
                    setTypeText(outputType, "Void");
                }
                default -> {
                    if (advancedPane != null) advancedPane.setExpanded(true);
                }
            }
            updateContract();
            updateAdvancedTitle();
            body.recheck();
        });

        var mainGrid = new GridPane();
        mainGrid.setHgap(10);
        mainGrid.setVgap(8);
        var m0 = new ColumnConstraints();
        m0.setPercentWidth(58);
        var m1 = new ColumnConstraints();
        m1.setPercentWidth(42);
        mainGrid.getColumnConstraints().addAll(m0, m1);

        mainGrid.add(field("Title *", "Name for this Routine, e.g. Summarize clipboard or Daily check.", title), 0, 0);
        mainGrid.add(field("Takes & returns", "Choose a quick preset or open Contract & advanced below for custom Java types.", signaturePreset), 1, 0);

        // --- Collapsed Contract & Advanced section ---
        imports.setPrefRowCount(2);
        imports.setMinHeight(48);
        imports.getStyleClass().add("routine-mono-area");
        imports.setPromptText("One fully qualified class per line (auto-added when inserting calls)");

        sharedOperations.setPrefRowCount(2);
        sharedOperations.setMinHeight(48);
        sharedOperations.getStyleClass().add("routine-mono-area");
        sharedOperations.setPromptText("e.g. MyOperation sharedOp");

        inputFields.setPrefRowCount(2);
        inputFields.setMinHeight(48);
        inputFields.getStyleClass().add("routine-mono-area");
        inputFields.setPromptText("Optional compound Input record fields (one per line):\ne.g. String text\nLong windowHandle");

        var advGrid = new GridPane();
        advGrid.setHgap(10);
        advGrid.setVgap(8);
        var a0 = new ColumnConstraints();
        a0.setPercentWidth(34);
        var a1 = new ColumnConstraints();
        a1.setPercentWidth(33);
        var a2 = new ColumnConstraints();
        a2.setPercentWidth(33);
        advGrid.getColumnConstraints().addAll(a0, a1, a2);

        var resumableRow = new HBox(6,
            resumable,
            new Label("Resumable"),
            helpBadge("Let this Routine pick up where it left off after a restart using checkpoint(value).")
        );
        resumableRow.setAlignment(Pos.CENTER_LEFT);

        advGrid.add(field("Family", "Optional group of interchangeable Operations. Picking one fills Input and Output automatically.", new HBox(4, family, clearFamily)), 0, 0);
        advGrid.add(field("Input type *", "Java type passed into execute(input, output), e.g. String or Void.", inputType), 1, 0);
        advGrid.add(field("Output type *", "Java type returned by execute(...), e.g. String or Void.", outputType), 2, 0);
        advGrid.add(field("Class name", "Auto-generated from Title. Only edit if you need a specific Java identifier.", className), 0, 1);
        advGrid.add(field("Description", "Short note explaining what this Routine does.", description), 1, 1, 2, 1);
        advGrid.add(resumableRow, 0, 2, 3, 1);
        advGrid.add(field("Imports", "Extra Java classes this Routine needs (auto-added for Toolkit & Operations).", imports), 0, 3, 2, 1);
        advGrid.add(field("Shared Operations", "Keep heavy Operations ready in memory.\nFormat: <Type> <name>", sharedOperations), 2, 3);
        advGrid.add(field("Compound input fields", "Optional fields generating an inner public record Input(...) when no Family is selected.\nFormat: <Type> <name>", inputFields), 0, 4, 3, 1);

        advancedPane = new TitledPane("Contract & advanced (String → String)", advGrid);
        advancedPane.getStyleClass().add("routine-advanced-pane");
        advancedPane.setExpanded(false);

        var headerCard = new VBox(8, mainGrid, advancedPane);
        headerCard.getStyleClass().add("routine-card");

        // --- Editor toolbar ---
        operationPicker.setPromptText("Pick an Operation…");
        operationPicker.setMaxWidth(Double.MAX_VALUE);
        operationPicker.setPrefWidth(240);
        operationPicker.setCellFactory(view -> operationCell());
        operationPicker.setButtonCell(operationCell());
        HBox.setHgrow(operationPicker, Priority.ALWAYS);

        var insertCallBtn = new Button("Insert call");
        insertCallBtn.setMinWidth(Region.USE_PREF_SIZE);
        insertCallBtn.setTooltip(new Tooltip("Insert a runnable core.run(...) call for the selected Operation and add its imports."));
        insertCallBtn.setOnAction(event -> insertSelectedOperationCall());

        var docsLink = new Hyperlink("Docs");
        docsLink.setMinWidth(Region.USE_PREF_SIZE);
        docsLink.setTooltip(new Tooltip("Open Javadoc for the selected Operation (or all documentation)."));
        docsLink.setOnAction(event -> openDocumentation());

        var bodyHeading = new Label("Instructions");
        bodyHeading.getStyleClass().add("routine-heading");
        var bodyHelp = helpBadge(
            "Write plain Java instructions for what this Routine should do.\n\n"
            + "• Use `input` to read what was passed in\n"
            + "• Use `core.run(...)` to run another Operation\n"
            + "• Use `return` to send back the result\n\n"
            + "Shortcuts:\n"
            + "• Type `@` (or Ctrl+Insert) to find an Operation by name\n"
            + "• Press Ctrl+Space for code suggestions"
        );

        var toolbar = new javafx.scene.layout.FlowPane(
            8, 6,
            bodyHeading,
            bodyHelp,
            buildTemplateMenu(),
            operationPicker,
            insertCallBtn,
            docsLink
        );
        toolbar.setAlignment(Pos.CENTER_LEFT);

        // --- Code area with subtle placeholder example ---
        var placeholder = new Label(BODY_PLACEHOLDER);
        placeholder.getStyleClass().add("routine-placeholder");
        placeholder.setMouseTransparent(true);
        placeholder.setAlignment(Pos.TOP_LEFT);
        javafx.scene.layout.StackPane.setAlignment(placeholder, Pos.TOP_LEFT);
        body.setPlaceholder(placeholder);
        body.setMinHeight(0);

        var bodyScroll = new VirtualizedScrollPane<>(body);
        bodyScroll.setMinHeight(0);

        // --- One quiet footer line + actions ---
        sigHint.getStyleClass().add("routine-sig-hint");
        sigHint.setWrapText(true);
        sigHint.setMaxWidth(Double.MAX_VALUE);
        sigHint.managedProperty().bind(sigHint.textProperty().isNotEmpty());
        sigHint.visibleProperty().bind(sigHint.textProperty().isNotEmpty());

        var save = new Button("Save");
        save.setMinWidth(Region.USE_PREF_SIZE);
        save.setOnAction(event -> save());

        var compile = new Button("Compile");
        compile.getStyleClass().add("routine-primary-button");
        compile.setMinWidth(Region.USE_PREF_SIZE);
        compile.setOnAction(event -> compile());

        openInPlayground.setMinWidth(Region.USE_PREF_SIZE);
        openInPlayground.setVisible(false);
        openInPlayground.setManaged(false);
        openInPlayground.setOnAction(event -> {
            if (onOpenInPlayground != null && activeSource != null) {
                onOpenInPlayground.accept(activeSource.className());
            }
        });

        restartCoreBtn.setMinWidth(Region.USE_PREF_SIZE);
        restartCoreBtn.setVisible(false);
        restartCoreBtn.setManaged(false);
        restartCoreBtn.setOnAction(event -> {
            if (onRestartCore != null) {
                restartCoreBtn.setVisible(false);
                restartCoreBtn.setManaged(false);
                onRestartCore.run();
            }
        });

        delete.setMinWidth(Region.USE_PREF_SIZE);
        delete.setDisable(true);
        delete.setOnAction(event -> deleteRoutine());

        editState.setStyle("-fx-text-fill: #9a6700; -fx-font-size: 12px;");

        var footerBar = new javafx.scene.layout.FlowPane(
            8, 6,
            save, compile, restartCoreBtn, openInPlayground, delete, editState, syntaxStatus
        );
        footerBar.getStyleClass().add("routine-footer-bar");
        footerBar.setAlignment(Pos.CENTER_LEFT);

        var editorCard = new VBox(8, toolbar, bodyScroll, sigHint, footerBar);
        editorCard.getStyleClass().add("routine-card");
        editorCard.setMinHeight(0);
        VBox.setVgrow(bodyScroll, Priority.ALWAYS);

        // --- Bottom tabs ---
        diagnostics.setEditable(false);
        diagnostics.setWrapText(true);
        diagnostics.getStyleClass().add("routine-mono-area");
        diagnostics.setPromptText("Compilation results appear here.");

        contract.setEditable(false);
        contract.setWrapText(true);
        contract.getStyleClass().add("routine-mono-area");

        diagnosticsTab = new Tab("Diagnostics", diagnostics);
        contractTab = new Tab("Reference", contract);
        toolkitTab = buildToolkitTab();
        bottomTabs.getTabs().addAll(diagnosticsTab, contractTab, toolkitTab);
        bottomTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        bottomTabs.setMinHeight(0);

        var editorSplit = new SplitPane(editorCard, bottomTabs);
        editorSplit.setOrientation(Orientation.VERTICAL);
        editorSplit.setDividerPositions(0.80);
        editorSplit.setMinWidth(0);

        editorWorkspace = new VBox(8, headerCard, editorSplit);
        editorWorkspace.setMinWidth(0);
        VBox.setVgrow(editorSplit, Priority.ALWAYS);
        rightHost.setCenter(editorWorkspace);

        var split = new SplitPane(sidebar, rightHost);
        split.setDividerPositions(0.24);
        setPadding(new Insets(10));
        setCenter(split);

        // --- Listeners ---
        className.textProperty().addListener((o, a, b) -> {
            if (!updatingClassName && activeSource == null) {
                customClassName = !b.isBlank();
            }
            updateDirty();
            body.recheck();
        });
        title.textProperty().addListener((o, a, b) -> {
            if (activeSource == null && !customClassName) {
                updatingClassName = true;
                try {
                    className.setText(classNameFromTitle(b));
                } finally {
                    updatingClassName = false;
                }
            }
            updateDirty();
        });
        description.textProperty().addListener((o, a, b) -> updateDirty());
        family.valueProperty().addListener((o, a, b) -> updateDirty());
        inputType.getEditor().textProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateAdvancedTitle(); updateParameterHint(); body.recheck(); });
        outputType.getEditor().textProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateAdvancedTitle(); updateParameterHint(); body.recheck(); });
        inputType.valueProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateAdvancedTitle(); updateParameterHint(); body.recheck(); });
        outputType.valueProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateAdvancedTitle(); updateParameterHint(); body.recheck(); });
        description.textProperty().addListener((o, a, b) -> updateAdvancedTitle());
        resumable.selectedProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateAdvancedTitle(); body.recheck(); });
        operationPicker.valueProperty().addListener((o, a, b) -> updateContract());
        imports.textProperty().addListener((o, a, b) -> { updateDirty(); updateAdvancedTitle(); });
        sharedOperations.textProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateAdvancedTitle(); });
        inputFields.textProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateAdvancedTitle(); body.recheck(); });
        body.textProperty().addListener((o, a, b) -> updateDirty());

        showSource(EMPTY);
        baseline = readForm();
        updateDirty();
        updateContract();
        updateAdvancedTitle();
        updateParameterHint();
    }

    private static Label helpBadge(String tooltipText) {
        var badge = new Label("?");
        badge.getStyleClass().add("routine-help-badge");
        var tip = new Tooltip(tooltipText);
        tip.setShowDelay(Duration.millis(150));
        tip.setShowDuration(Duration.seconds(15));
        tip.setHideDelay(Duration.millis(100));
        tip.setWrapText(true);
        tip.setMaxWidth(320);
        badge.setTooltip(tip);
        return badge;
    }

    private static VBox field(String labelText, String tooltipText, Node control) {
        var lbl = new Label(labelText);
        lbl.getStyleClass().add("routine-label");
        var header = new HBox(5, lbl, helpBadge(tooltipText));
        header.setAlignment(Pos.CENTER_LEFT);
        var box = new VBox(3, header, control);
        box.setMinWidth(0);
        return box;
    }

    private Tab buildToolkitTab() {
        toolkitFilter.setPromptText("Filter discovered Toolkit types and members…");
        HBox.setHgrow(toolkitFilter, Priority.ALWAYS);

        var openAllDocs = new Button("Open Toolkit Javadoc");
        openAllDocs.setMinWidth(Region.USE_PREF_SIZE);
        openAllDocs.setOnAction(e -> openToolkitDocumentation(null));

        toolkitFilter.textProperty().addListener((o, prev, value) -> {
            String needle = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
            filteredToolkit.setPredicate(entry -> {
                if (needle.isEmpty()) return true;
                if (entry.simpleName().toLowerCase(Locale.ROOT).contains(needle)
                    || entry.qualifiedName().toLowerCase(Locale.ROOT).contains(needle)
                    || entry.kind().toLowerCase(Locale.ROOT).contains(needle)) {
                    return true;
                }
                for (String nested : entry.nestedSimpleNames()) {
                    if (nested.toLowerCase(Locale.ROOT).contains(needle)) return true;
                }
                for (var member : entry.members()) {
                    if (member.label().toLowerCase(Locale.ROOT).contains(needle)) return true;
                }
                return false;
            });
            if (!filteredToolkit.isEmpty() && toolkitList.getSelectionModel().getSelectedItem() == null) {
                toolkitList.getSelectionModel().selectFirst();
            }
        });

        toolkitList.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(ToolkitJavadocIndex.ToolkitType entry, boolean empty) {
                super.updateItem(entry, empty);
                if (empty || entry == null) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                    return;
                }
                var nameLabel = new Label(entry.simpleName());
                nameLabel.setStyle("-fx-font-weight: 600; -fx-font-size: 12px;");
                var kindLabel = new Label(entry.kind());
                kindLabel.setStyle("-fx-font-size: 10.5px; -fx-text-fill: #656d76;");
                var spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                var row = new HBox(6, nameLabel, spacer, kindLabel);
                row.setAlignment(Pos.CENTER_LEFT);
                setText(null);
                setGraphic(row);
                setTooltip(new Tooltip(entry.qualifiedName()));
            }
        });

        var titleLbl = new Label();
        titleLbl.getStyleClass().add("routine-heading");
        this.toolkitTitleLabel = titleLbl;

        var membersArea = new TextArea();
        membersArea.setEditable(false);
        membersArea.setWrapText(true);
        membersArea.setPrefRowCount(6);
        membersArea.setMinHeight(72);
        membersArea.getStyleClass().add("routine-mono-area");
        VBox.setVgrow(membersArea, Priority.ALWAYS);
        this.toolkitMembersArea = membersArea;

        var importBtn = new Button("Insert & import");
        importBtn.setMinWidth(Region.USE_PREF_SIZE);
        importBtn.setTooltip(new Tooltip("Insert this Toolkit type name at the caret and add its import."));
        importBtn.setOnAction(e -> insertToolkitType(toolkitList.getSelectionModel().getSelectedItem()));
        this.toolkitImportButton = importBtn;

        var openDocsBtn = new Button("Open Javadoc");
        openDocsBtn.setMinWidth(Region.USE_PREF_SIZE);
        openDocsBtn.setOnAction(e -> {
            var selected = toolkitList.getSelectionModel().getSelectedItem();
            openToolkitDocumentation(selected == null ? null : selected.qualifiedName());
        });

        var actions = new HBox(8, importBtn, openDocsBtn);
        actions.setAlignment(Pos.CENTER_LEFT);

        var detail = new VBox(6, titleLbl, membersArea, actions);
        detail.setPadding(new Insets(6, 8, 6, 8));
        detail.setMinWidth(0);

        toolkitList.getSelectionModel().selectedItemProperty().addListener((o, prev, selected) -> {
            boolean has = selected != null;
            importBtn.setDisable(!has);
            if (!has) {
                titleLbl.setText(toolkitIndex.isEmpty() ? "Toolkit index unavailable" : "Select a Toolkit type");
                membersArea.setText(toolkitIndex.isEmpty() ? emptyToolkitMessage() : "");
                return;
            }
            titleLbl.setText(selected.simpleName() + "  (" + selected.qualifiedName() + ")");
            membersArea.setText(formatToolkitTypeDetails(selected));
        });
        if (!toolkitItems.isEmpty()) {
            toolkitList.getSelectionModel().selectFirst();
        } else {
            importBtn.setDisable(true);
            titleLbl.setText("Toolkit index unavailable");
            membersArea.setText(emptyToolkitMessage());
        }

        var split = new SplitPane(toolkitList, detail);
        split.setDividerPositions(0.30);
        split.setMinHeight(0);
        VBox.setVgrow(split, Priority.ALWAYS);

        var topBar = new HBox(8, toolkitFilter, openAllDocs);
        topBar.setAlignment(Pos.CENTER_LEFT);

        var warning = new Label();
        warning.setWrapText(true);
        warning.getStyleClass().add("dashboard-muted");
        boolean showWarning = !toolkitIndex.isEmpty() && !toolkitIndex.warning().isBlank();
        warning.setText(showWarning ? toolkitIndex.warning() : "");
        warning.setVisible(showWarning);
        warning.setManaged(showWarning);
        this.toolkitWarningLabel = warning;

        var root = new VBox(6, topBar, warning, split);
        root.setPadding(new Insets(6));
        root.setMinHeight(0);
        return new Tab("Toolkit", root);
    }

    private String emptyToolkitMessage() {
        if (!toolkitIndex.warning().isBlank()) return toolkitIndex.warning();
        return "Generate or install Javadoc to browse discovered escoria.toolkit types here, or click \"Open Toolkit Javadoc\".";
    }

    private String formatToolkitTypeDetails(ToolkitJavadocIndex.ToolkitType type) {
        var sb = new StringBuilder();
        sb.append(type.kind()).append(" ").append(type.qualifiedName()).append("\n");
        if (!type.nestedSimpleNames().isEmpty()) {
            sb.append("\nNested types:\n");
            for (String nested : type.nestedSimpleNames()) {
                sb.append("  ").append(type.simpleName()).append(".").append(nested).append("\n");
            }
        }
        if (!type.members().isEmpty()) {
            sb.append("\nMembers:\n");
            for (var member : type.members()) {
                sb.append("  ").append(member.label()).append("\n");
            }
        }
        return sb.toString().stripTrailing();
    }

    private void insertToolkitType(ToolkitJavadocIndex.ToolkitType type) {
        if (type == null) return;
        addEditorImport(type.topLevelImport());
        body.replaceSelection(type.simpleName());
        body.requestFocus();
    }

    private void openToolkitDocumentation(String className) {
        try {
            if (className != null && !className.isBlank()) {
                Documentation.open(className);
            } else {
                Documentation.openToolkit();
            }
        } catch (IOException | UnsupportedOperationException failure) {
            diagnostics.setText("Could not open Javadoc: " + failure.getMessage());
            bottomTabs.getSelectionModel().select(diagnosticsTab);
        }
    }

    MenuButton buildTemplateMenu() {
        var menu = new MenuButton("Template");
        menu.setMinWidth(Region.USE_PREF_SIZE);
        menu.setTooltip(new Tooltip("Insert a starter Java snippet into the body."));

        menu.getItems().addAll(
            templateItem("Show desktop text notice (Toolkit)", () -> {
                addEditorImport("escoria.toolkit.DesktopText");
                addEditorImport("java.time.Duration");
                addEditorImport("java.io.IOException");
                addEditorImport("java.io.UncheckedIOException");
                return "try {\n"
                    + "    DesktopText.showText(\"Hello from escorIA\", Duration.ofSeconds(3));\n"
                    + "    return \"Shown\";\n"
                    + "} catch (IOException failure) {\n"
                    + "    throw new UncheckedIOException(failure);\n"
                    + "} catch (InterruptedException stopped) {\n"
                    + "    Thread.currentThread().interrupt();\n"
                    + "    throw new IllegalStateException(stopped);\n"
                    + "}\n";
            }),
            templateItem("Read selected text under pointer (Toolkit)", () -> {
                addEditorImport("escoria.toolkit.DesktopSelection");
                addEditorImport("java.io.IOException");
                addEditorImport("java.io.UncheckedIOException");
                return "try {\n"
                    + "    var selection = DesktopSelection.system();\n"
                    + "    return selection.isPresent() ? selection.get().underPointer().orElse(\"\") : \"\";\n"
                    + "} catch (IOException failure) {\n"
                    + "    throw new UncheckedIOException(failure);\n"
                    + "} catch (InterruptedException stopped) {\n"
                    + "    Thread.currentThread().interrupt();\n"
                    + "    throw new IllegalStateException(stopped);\n"
                    + "}\n";
            }),
            templateItem("Save a note to Retained Information (Toolkit)", () -> {
                addEditorImport("escoria.toolkit.RetainedInformation");
                return "new RetainedInformation().writeText(\"notes\", \"quick-note\", input == null ? \"\" : String.valueOf(input));\n"
                    + "return \"Saved\";\n";
            }),
            templateItem("Ask owner & notify", () ->
                "core.notifyOwner(\"Working...\");\nString answer = core.askOwner(\"Proceed?\");\nreturn answer;\n"),
            templateItem("Run selected Operation", () -> {
                var selected = operationPicker.getValue();
                if (selected == null) {
                    diagnostics.setText("Pick an Operation from the dropdown next to Template first, then try again.");
                    bottomTabs.getSelectionModel().select(diagnosticsTab);
                    operationPicker.requestFocus();
                    return "";
                }
                addSelectedOperationImport();
                String varName = uniqueVarName(ClassNames.display(selected.className()));
                return operationCallSnippet(selected, varName) + "\nreturn " + varName + ";\n";
            }),
            templateItem("Resumable checkpoint", () -> {
                resumable.setSelected(true);
                return "var step1 = input;\ncheckpoint(step1);\nreturn step1;\n";
            })
        );
        return menu;
    }

    private MenuItem templateItem(String label, java.util.function.Supplier<String> snippet) {
        var item = new MenuItem(label);
        item.setOnAction(e -> {
            body.replaceSelection(snippet.get());
            body.requestFocus();
        });
        return item;
    }

    String operationCallSnippet(OperationDTO op) {
        return operationCallSnippet(op, uniqueVarName(ClassNames.display(op.className())));
    }

    private String operationCallSnippet(OperationDTO op, String varName) {
        String opDisplay = ClassNames.display(op.className());
        String returnComment = "";
        if (op.outputType() != null && op.outputType().name() != null) {
            String outDisplay = ClassNames.display(op.outputType().name());
            if (op.outputType().fields() != null && !op.outputType().fields().isEmpty()) {
                returnComment = " // returns " + outDisplay + " (" + formatFields(op.outputType()) + ")";
            } else {
                returnComment = " // returns " + outDisplay;
            }
        }
        if (op.inputType() == null || op.inputType().name().equals("java.lang.Void")) {
            return "var " + varName + " = core.run(" + opDisplay + ".class, null).await();" + returnComment;
        }
        String routineInput = getTypeText(inputType);
        String inputExpr;
        if (!routineInput.isBlank() && sameType(op.inputType().name(), routineInput)) {
            inputExpr = "input";
        } else {
            inputExpr = constructorSkeleton(op.inputType(), true);
        }
        return "var " + varName + " = core.run(\n    " + opDisplay + ".class,\n    "
            + inputExpr.replace("\n", "\n    ") + "\n).await();" + returnComment;
    }

    String uniqueVarName(String opDisplay) {
        String simple = opDisplay.contains(".")
            ? opDisplay.substring(opDisplay.lastIndexOf('.') + 1)
            : opDisplay;
        String base = simple.isEmpty() ? "result"
            : Character.toLowerCase(simple.charAt(0)) + simple.substring(1) + "Result";
        String bodyText = body.getText();
        if (!Pattern.compile("\\b" + Pattern.quote(base) + "\\b").matcher(bodyText).find()) {
            return base;
        }
        for (int i = 2; i < 100; i++) {
            String candidate = base + i;
            if (!Pattern.compile("\\b" + Pattern.quote(candidate) + "\\b").matcher(bodyText).find()) {
                return candidate;
            }
        }
        return base + System.currentTimeMillis();
    }

    private static void configureTypeCombo(ComboBox<String> combo) {
        combo.setEditable(true);
        combo.setMaxWidth(Double.MAX_VALUE);
        combo.setMinWidth(0);
        combo.getEditor().setPromptText("e.g. String");
        combo.getItems().setAll("String", "Integer", "Double", "Boolean", "Void");
    }

    private static String getTypeText(ComboBox<String> combo) {
        String editorText = combo.getEditor().getText();
        if (editorText != null) return editorText.strip();
        String value = combo.getValue();
        return value == null ? "" : value.strip();
    }

    private static void setTypeText(ComboBox<String> combo, String text) {
        String clean = text == null ? "" : text;
        combo.setValue(clean);
        combo.getEditor().setText(clean);
    }

    private void populateTypeChoices() {
        var types = new LinkedHashSet<String>();
        types.addAll(List.of("String", "Integer", "Double", "Boolean", "Void"));
        for (var fam : family.getItems()) {
            if (fam.inputType() != null && !fam.inputType().isBlank()) types.add(fam.inputType());
            if (fam.outputType() != null && !fam.outputType().isBlank()) types.add(fam.outputType());
        }
        for (var op : operationPicker.getItems()) {
            if (op.inputType() != null && op.inputType().name() != null && !op.inputType().name().isBlank()) {
                types.add(op.inputType().name());
            }
            if (op.outputType() != null && op.outputType().name() != null && !op.outputType().name().isBlank()) {
                types.add(op.outputType().name());
            }
        }
        String currentIn = getTypeText(inputType);
        String currentOut = getTypeText(outputType);
        inputType.getItems().setAll(types);
        outputType.getItems().setAll(types);
        setTypeText(inputType, currentIn);
        setTypeText(outputType, currentOut);
    }

    private void updateAdvancedTitle() {
        if (advancedPane == null) return;
        List<String> fields = readLines(inputFields);
        String inLabel = !fields.isEmpty() && family.getValue() == null
            ? "Input(" + fields.size() + (fields.size() == 1 ? " field)" : " fields)")
            : getTypeText(inputType);
        String outLabel = getTypeText(outputType);
        String sig = (inLabel.isEmpty() ? "?" : ClassNames.display(inLabel))
            + " → " + (outLabel.isEmpty() ? "?" : ClassNames.display(outLabel));
        syncPresetChoice(fields.isEmpty() ? getTypeText(inputType) : "", outLabel);
        var summary = new ArrayList<String>();
        summary.add(sig);
        if (family.getValue() != null) summary.add(ClassNames.display(family.getValue().className()));
        if (resumable.isSelected()) summary.add("Resumable");
        int importCount = readLines(imports).size();
        if (importCount > 0) summary.add(importCount + (importCount == 1 ? " import" : " imports"));
        int sharedCount = readLines(sharedOperations).size();
        if (sharedCount > 0) summary.add(sharedCount + " shared");
        advancedPane.setText("Contract & advanced — " + String.join(", ", summary));
    }

    private void syncPresetChoice(String inType, String outType) {
        if (syncingPreset) return;
        syncingPreset = true;
        try {
            if (family.getValue() != null) {
                signaturePreset.setValue("Custom Java types / Family…");
            } else if ("String".equals(inType) && "String".equals(outType)) {
                signaturePreset.setValue("Text input → Text output");
            } else if ("Void".equals(inType) && "String".equals(outType)) {
                signaturePreset.setValue("No input (runs on hotkey/schedule) → Text output");
            } else if ("Void".equals(inType) && "Void".equals(outType)) {
                signaturePreset.setValue("No input → No output (action only)");
            } else {
                signaturePreset.setValue("Custom Java types / Family…");
            }
        } finally {
            syncingPreset = false;
        }
    }

    private static String defaultLiteral(TypeDTO type) {
        if (type == null || type.name() == null) return "null";
        String name = type.name();
        if (type.enumValues() != null && !type.enumValues().isEmpty()) {
            return ClassNames.display(name) + "." + type.enumValues().getFirst();
        }
        if (name.startsWith("java.util.List<")) return "List.of()";
        if (name.endsWith("[]")) return "new " + name.substring(0, name.length() - 2) + "[0]";
        return switch (name) {
            case "java.lang.String" -> "\"\"";
            case "int", "java.lang.Integer", "long", "java.lang.Long" -> "0";
            case "double", "java.lang.Double", "float", "java.lang.Float" -> "0.0";
            case "boolean", "java.lang.Boolean" -> "false";
            default -> "null";
        };
    }

    private static String constructorSkeleton(TypeDTO type) {
        return constructorSkeleton(type, false);
    }

    private static String constructorSkeleton(TypeDTO type, boolean multiline) {
        String display = ClassNames.display(type.name());
        if (type.fields() == null || type.fields().isEmpty()) {
            return defaultLiteral(type);
        }
        var args = type.fields().stream()
            .map(f -> defaultLiteral(f.type()) + " /* "
                + ClassNames.display(f.type() == null ? "?" : f.type().name())
                + " " + f.name() + " */")
            .toList();
        if (!multiline || args.size() == 1) {
            return "new " + display + "(" + String.join(", ", args) + ")";
        }
        return "new " + display + "(\n    " + String.join(",\n    ", args) + "\n)";
    }

    private void insertSelectedOperationCall() {
        var selected = operationPicker.getValue();
        if (selected == null) {
            diagnostics.setText("Pick an Operation from the dropdown to insert its call.");
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            operationPicker.requestFocus();
            return;
        }
        addSelectedOperationImport();
        body.replaceSelection(operationCallSnippet(selected) + "\n");
        body.requestFocus();
    }

    private void applyShortcuts() {
        body.setShortcuts(
            keyBindings.get(KeyBindings.INSERT_BY_TITLE),
            keyBindings.get(KeyBindings.SUGGESTIONS)
        );
        body.recheck();
    }

    static String classNameFromTitle(String title) {
        if (title == null || title.isBlank()) return "";
        var result = new StringBuilder();
        for (String part : title.strip().split("[^A-Za-z0-9]+")) {
            if (part.isEmpty()) continue;
            result.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) result.append(part.substring(1));
        }
        if (result.isEmpty()) return "";
        if (Character.isDigit(result.charAt(0))) {
            result.insert(0, "Routine");
        }
        return result.toString();
    }

    String headerValidationError() {
        String name = className.getText().strip();
        if (name.isBlank()) {
            return "Enter a Title.";
        }
        for (String part : name.split("\\.", -1)) {
            if (!SourceVersion.isIdentifier(part) || SourceVersion.isKeyword(part)) {
                return "Class name '" + name + "' is not a valid Java class name.";
            }
        }
        if (activeSource == null || !activeSource.className().equalsIgnoreCase(name)) {
            for (var existing : allRoutines) {
                if (existing.className() != null && existing.className().equalsIgnoreCase(name)) {
                    return "A Routine named '" + existing.className() + "' already exists — pick a different Title.";
                }
            }
        }
        boolean hasInput = !getTypeText(inputType).isBlank() || !readLines(inputFields).isEmpty();
        if (family.getValue() == null
            && (!hasInput || getTypeText(outputType).isBlank())) {
            return "Select a Family, or enter both Input type (or compound input fields) and Output type.";
        }
        return "";
    }

    private Set<String> knownOperationClassNames() {
        var names = new java.util.HashSet<String>();
        for (var operation : operationPicker.getItems()) {
            names.add(ClassNames.display(operation.className()));
            names.add(operation.className().replace('$', '.'));
        }
        for (var routine : allRoutines) {
            if (routine.className() != null && !routine.className().isBlank()) {
                names.add(ClassNames.display(routine.className()));
                names.add(routine.className().replace('$', '.'));
            }
        }
        return names;
    }

    private void updateParameterHint() {
        String text = body.getText();
        int caret = Math.max(0, Math.min(body.getCaretPosition(), text.length()));
        String before = text.substring(0, caret);

        var newMatcher = Pattern.compile(
            "\\bnew\\s+([A-Za-z_][A-Za-z0-9_.]*)\\s*\\([^);]*$"
        ).matcher(before);
        if (newMatcher.find()) {
            String ctorType = newMatcher.group(1);
            for (TypeDTO type : knownTypes()) {
                if (sameType(type.name(), ctorType) && type.fields() != null && !type.fields().isEmpty()) {
                    sigHint.setText(ClassNames.display(type.name()) + "(" + formatFields(type) + ")");
                    return;
                }
            }
        }

        var runMatcher = Pattern.compile(
            "\\bcore\\s*\\.\\s*run\\s*\\(\\s*([A-Za-z_][A-Za-z0-9_.]*)(?:\\.class)?[^;]*$"
        ).matcher(before);
        if (runMatcher.find()) {
            String opName = runMatcher.group(1);
            for (var op : operationPicker.getItems()) {
                if (sameType(op.className(), opName)) {
                    String inDesc = op.inputType() == null ? "?" : ClassNames.display(op.inputType().name());
                    String outDesc = op.outputType() == null ? "?" : ClassNames.display(op.outputType().name());
                    sigHint.setText(ClassNames.display(op.className()) + ".class : " + inDesc + " -> " + outDesc);
                    return;
                }
            }
        }

        sigHint.setText("");
    }

    private static String formatFields(TypeDTO type) {
        return String.join(", ", type.fields().stream()
            .map(f -> ClassNames.display(f.type() == null ? "?" : f.type().name()) + " " + f.name())
            .toList());
    }

    public void ensureLoaded() {
        if (requestInFlight) return;
        if (!loaded) {
            refresh();
        } else if (loadedGeneration != CoreRequest.connectionGeneration()) {
            refreshMetadataPreservingDraft();
        }
    }

    private void refreshMetadataPreservingDraft() {
        request(client -> new LoadedData(
            client.getFamilies(),
            client.getOperations(),
            client.getRoutines()
        ), data -> {
            boolean dirty = isDirty();
            applyLoadedData(data, !dirty);
        });
    }

    private ListCell<FamilyDTO> familyCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(FamilyDTO item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : ClassNames.display(item.className()));
                setTooltip(empty || item == null ? null : new Tooltip(item.className()));
            }
        };
    }

    private ListCell<OperationDTO> operationCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(OperationDTO item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setTooltip(null);
                    return;
                }
                String label = item.title() != null && !item.title().isBlank()
                    ? item.title() + " (" + ClassNames.display(item.className()) + ")"
                    : ClassNames.display(item.className());
                setText(label);
                setTooltip(new Tooltip(item.className()));
            }
        };
    }

    private void updateContract() {
        var lines = new StringBuilder();
        var selectedFamily = family.getValue();
        List<String> fields = selectedFamily == null ? readLines(inputFields) : List.of();
        String input = selectedFamily != null
            ? selectedFamily.inputType()
            : (!fields.isEmpty() ? "Input" : getTypeText(inputType));
        String output = selectedFamily == null ? getTypeText(outputType) : selectedFamily.outputType();

        lines.append("execute signature:\n  ")
            .append(output.isBlank() ? "<Output>" : ClassNames.display(output)).append(" execute(")
            .append(input.isBlank() ? "<Input>" : ClassNames.display(input)).append(" input, Consumer<")
            .append(output.isBlank() ? "<Output>" : ClassNames.display(output)).append("> output)\n");
        if (!fields.isEmpty()) {
            lines.append("  public record Input(").append(String.join(", ", fields)).append(") {}\n");
        }
        lines.append("\n")
            .append("Helpers:\n")
            .append("  core.run(Op.class, input).await()\n")
            .append("  output.accept(value)\n")
            .append("  core.askOwner(message)\n")
            .append("  core.notifyOwner(message)\n");
        if (resumable.isSelected()) {
            lines.append("  checkpoint(values...)\n");
        }
        lines.append("\nToolkit helpers:\n")
            .append("  See the Toolkit tab or click Docs to browse discovered escoria.toolkit facilities.\n");

        if (selectedFamily != null) {
            lines.append("\nFamily: ").append(ClassNames.display(selectedFamily.className()))
                .append(" (").append(selectedFamily.className()).append(")\n");
            appendKnownType(lines, "Input", selectedFamily.inputType());
            appendKnownType(lines, "Output", selectedFamily.outputType());
        }

        var operation = operationPicker.getValue();
        if (operation != null) {
            lines.append("\nSelected Operation: ").append(ClassNames.display(operation.className()))
                .append(" (").append(operation.className()).append(")\n")
                .append(operationCallSnippet(operation)).append("\n");
            appendType(lines, "Input", operation.inputType(), "  ");
            appendType(lines, "Output", operation.outputType(), "  ");
        }
        contract.setText(lines.toString());
    }

    private void appendKnownType(StringBuilder lines, String label, String name) {
        TypeDTO type = null;
        for (var operation : operationPicker.getItems()) {
            if (operation.inputType() != null && name.equals(operation.inputType().name())) {
                type = operation.inputType();
                break;
            }
            if (operation.outputType() != null && name.equals(operation.outputType().name())) {
                type = operation.outputType();
                break;
            }
        }
        if (type == null) {
            lines.append("  ").append(label).append(": ")
                .append(ClassNames.display(name)).append(" (").append(name).append(")\n");
        } else {
            appendType(lines, label, type, "  ");
        }
    }

    private static void appendType(StringBuilder lines, String label, TypeDTO type, String indent) {
        if (type == null) return;
        lines.append(indent).append(label).append(": ")
            .append(ClassNames.display(type.name())).append(" (")
            .append(type.name()).append(")\n");
        if (type.enumValues() != null) {
            lines.append(indent).append("  enum: ")
                .append(String.join(", ", type.enumValues())).append('\n');
        }
        if (type.elementType() != null) {
            appendType(lines, "element", type.elementType(), indent + "  ");
        }
        if (type.fields() != null) {
            for (FieldDTO field : type.fields()) {
                appendType(lines, field.name(), field.type(), indent + "  ");
            }
        }
    }

    void addSelectedOperationImport() {
        var operation = operationPicker.getValue();
        if (operation == null) return;
        var existing = new ArrayList<>(readImports());
        var normalized = new LinkedHashSet<String>();
        for (String line : existing) {
            String norm = normalizeImportEntry(line);
            if (!norm.isEmpty()) normalized.add(norm);
        }
        var toAdd = new LinkedHashSet<String>();
        String opImport = topLevelImportName(operation.className());
        if (opImport != null) toAdd.add(opImport);
        addImportableType(toAdd, operation.inputType(), new HashSet<>());
        addImportableType(toAdd, operation.outputType(), new HashSet<>());
        boolean changed = false;
        for (String candidate : toAdd) {
            String resolved = topLevelImportName(candidate);
            if (resolved != null && normalized.add(resolved)) {
                existing.add(resolved);
                changed = true;
            }
        }
        if (changed) {
            imports.setText(String.join("\n", existing));
        }
    }

    private static void addImportableType(Set<String> target, TypeDTO type, Set<String> seen) {
        if (type == null || type.name() == null || !seen.add(type.name())) return;
        String raw = stripArraySuffix(stripWildcardBound(type.name().strip()));
        int genericStart = raw.indexOf('<');
        if (genericStart >= 0) {
            String outer = raw.substring(0, genericStart).strip();
            String outerImport = topLevelImportName(outer);
            if (outerImport != null) {
                target.add(outerImport);
            }
        } else if (!raw.isEmpty()) {
            if (type.elementType() != null && !type.name().endsWith("[]")) {
                target.add("java.util.List");
            }
            String resolved = topLevelImportName(raw);
            if (resolved != null) {
                target.add(resolved);
            }
        }
        addImportableType(target, type.elementType(), seen);
        if (type.fields() != null) {
            for (FieldDTO field : type.fields()) {
                addImportableType(target, field.type(), seen);
            }
        }
    }

    private static String stripArraySuffix(String name) {
        while (name.endsWith("[]")) {
            name = name.substring(0, name.length() - 2);
        }
        return name;
    }

    private static String stripWildcardBound(String name) {
        if (name == null) return "";
        String s = name.strip();
        if (s.equals("?")) return "";
        if (s.startsWith("?")) {
            String rest = s.substring(1).stripLeading();
            if (rest.startsWith("extends ") || rest.startsWith("extends\t")) {
                return rest.substring("extends".length()).strip();
            }
            if (rest.startsWith("super ") || rest.startsWith("super\t")) {
                return rest.substring("super".length()).strip();
            }
            return "";
        }
        return s;
    }

    private static boolean isValidQualifiedIdentifier(String qname) {
        if (qname == null || qname.isBlank()) return false;
        for (String part : qname.split("\\.", -1)) {
            if (!SourceVersion.isIdentifier(part) || SourceVersion.isKeyword(part)) {
                return false;
            }
        }
        return true;
    }

    static String normalizeImportEntry(String entry) {
        if (entry == null) return "";
        String normalized = entry.strip();
        if (normalized.startsWith("import ")) {
            normalized = normalized.substring("import ".length()).strip();
        }
        if (normalized.endsWith(";")) {
            normalized = normalized.substring(0, normalized.length() - 1).strip();
        }
        return normalized.replace('$', '.');
    }

    static String topLevelImportName(String className) {
        if (className == null || className.isBlank()) return null;
        String canonical = normalizeImportEntry(className);
        if (canonical.startsWith("static ")) {
            String rest = canonical.substring("static ".length()).strip();
            String target = rest.endsWith(".*") ? rest.substring(0, rest.length() - 2) : rest;
            return target.contains(".") && isValidQualifiedIdentifier(target) ? "static " + rest : null;
        }
        canonical = stripWildcardBound(canonical);
        if (!canonical.contains(".") || canonical.contains("<") || canonical.endsWith("[]")) {
            return null;
        }
        if (canonical.endsWith(".*")) {
            String pkg = canonical.substring(0, canonical.length() - 2);
            return isValidQualifiedIdentifier(pkg) ? canonical : null;
        }
        if (!isValidQualifiedIdentifier(canonical)) {
            return null;
        }
        String display = ClassNames.display(canonical);
        int start = canonical.length() - display.length();
        int nested = display.indexOf('.');
        String resolved = nested < 0 ? canonical : canonical.substring(0, start) + display.substring(0, nested);
        if (resolved.startsWith("java.lang.") && resolved.indexOf('.', "java.lang.".length()) < 0) {
            return null;
        }
        return resolved;
    }

    private List<RoutineCodeArea.TitleEntry> titleEntries() {
        var entries = new LinkedHashMap<String, RoutineCodeArea.TitleEntry>();
        for (var operation : operationPicker.getItems()) {
            addTitleEntry(entries, operation.title(), operation.className());
        }
        for (var routine : allRoutines) {
            addTitleEntry(entries, routine.title(), routine.className());
        }
        return List.copyOf(entries.values());
    }

    private static void addTitleEntry(
        Map<String, RoutineCodeArea.TitleEntry> target,
        String title,
        String className
    ) {
        if (title == null || title.isBlank() || className == null || className.isBlank()) return;
        String canonical = className.replace('$', '.');
        String display = ClassNames.display(canonical);
        String importName = topLevelImportName(canonical);
        target.putIfAbsent(canonical, new RoutineCodeArea.TitleEntry(title.strip(), display, importName));
    }

    void addEditorImport(String name) {
        String resolved = topLevelImportName(name);
        if (resolved == null) return;
        var existing = new ArrayList<>(readImports());
        var normalized = new LinkedHashSet<String>();
        for (String line : existing) {
            String norm = normalizeImportEntry(line);
            if (!norm.isEmpty()) normalized.add(norm);
        }
        if (normalized.add(resolved)) {
            existing.add(resolved);
            imports.setText(String.join("\n", existing));
        }
    }

    private List<RoutineCodeArea.Suggestion> editorSuggestions() {
        var result = new ArrayList<RoutineCodeArea.Suggestion>();
        String before = body.getText().substring(0, body.getCaretPosition());
        int prefix = before.length();
        while (prefix > 0 && Character.isJavaIdentifierPart(before.charAt(prefix - 1))) prefix--;
        String context = before.substring(0, prefix);

        if (Pattern.compile("(?s)(?:^|.*[^A-Za-z0-9_.$])core\\s*\\.\\s*$").matcher(context).matches()) {
            for (String value : List.of(
                "run(",
                "askOwner(",
                "notifyOwner(",
                "getRun(",
                "getDatabase()",
                "getSystemResources()",
                "getOperations()",
                "getFamilies()"
            )) {
                result.add(new RoutineCodeArea.Suggestion(value, null));
            }
        } else if (Pattern.compile("(?s)(?:^|.*[^A-Za-z0-9_.$])output\\s*\\.\\s*$").matcher(context).matches()) {
            result.add(new RoutineCodeArea.Suggestion("accept(", null));
        } else if (Pattern.compile("(?s).*\\bcore\\s*\\.\\s*run\\s*\\(\\s*$").matcher(context).matches()) {
            for (var operation : operationPicker.getItems()) {
                String canonical = operation.className().replace('$', '.');
                result.add(new RoutineCodeArea.Suggestion(
                    ClassNames.display(canonical) + ".class",
                    topLevelImportName(canonical)
                ));
            }
            for (var item : family.getItems()) {
                String canonical = item.className().replace('$', '.');
                result.add(new RoutineCodeArea.Suggestion(
                    ClassNames.display(canonical) + ".class",
                    topLevelImportName(canonical)
                ));
            }
            for (String declaration : readLines(sharedOperations)) {
                var parts = declaration.strip().split("\\s+");
                if (parts.length == 2) {
                    result.add(new RoutineCodeArea.Suggestion(parts[1], null));
                }
            }
        } else if (Pattern.compile("(?s).*\\bnew\\s+$").matcher(context).matches()) {
            for (TypeDTO type : knownTypes()) {
                if (type.fields() == null || type.fields().isEmpty()) continue;
                result.add(new RoutineCodeArea.Suggestion(
                    constructorSkeleton(type).substring(4),
                    topLevelImportName(type.name())
                ));
            }
            addToolkitConstructorSuggestions(result);
        } else if (context.endsWith(".")) {
            var receiverMatcher = Pattern.compile("(?s)(?:^|.*[^A-Za-z0-9_.$])([A-Za-z_][A-Za-z0-9_.]*)\\s*\\.$").matcher(context);
            if (receiverMatcher.matches()) {
                String receiver = receiverMatcher.group(1);
                if ("input".equals(receiver)) {
                    addMembersForType(result, getTypeText(inputType));
                } else {
                    addToolkitStaticMembers(result, receiver);
                    addNestedTypes(result, receiver);
                    addEnumSuggestions(result, receiver);
                    String sharedType = sharedOperationType(receiver);
                    if (sharedType != null) {
                        addMembersForType(result, sharedType);
                    }
                }
            }
        } else {
            for (var operation : operationPicker.getItems()) addTypeSuggestion(result, operation.className());
            for (var item : family.getItems()) addTypeSuggestion(result, item.className());
            for (TypeDTO type : knownTypes()) {
                addTypeSuggestion(result, type.name());
                if (type.fields() != null && !type.fields().isEmpty()) {
                    result.add(new RoutineCodeArea.Suggestion(
                        constructorSkeleton(type),
                        topLevelImportName(type.name())
                    ));
                }
            }
            for (String value : List.of(
                "core",
                "core.run(",
                "core.askOwner(",
                "core.notifyOwner(",
                "input",
                "output",
                "output.accept("
            )) {
                result.add(new RoutineCodeArea.Suggestion(value, null));
            }
            if (resumable.isSelected()) {
                result.add(new RoutineCodeArea.Suggestion("checkpoint(", null));
            }
            for (String declaration : readLines(sharedOperations)) {
                var parts = declaration.strip().split("\\s+");
                if (parts.length == 2) {
                    result.add(new RoutineCodeArea.Suggestion(parts[1], null));
                }
            }
            addTopLevelToolkitSuggestions(result);
        }
        return result;
    }

    private void addTopLevelToolkitSuggestions(List<RoutineCodeArea.Suggestion> result) {
        for (var type : toolkitIndex.allTypes()) {
            result.add(new RoutineCodeArea.Suggestion(type.simpleName(), type.topLevelImport()));
        }
    }

    private void addToolkitConstructorSuggestions(List<RoutineCodeArea.Suggestion> result) {
        for (var type : toolkitIndex.allTypes()) {
            boolean hasCtor = false;
            boolean hasNoArgCtor = false;
            for (var member : type.members()) {
                if (member.kind() == ToolkitJavadocIndex.MemberKind.CONSTRUCTOR) {
                    hasCtor = true;
                    if (member.label().endsWith("()")) {
                        hasNoArgCtor = true;
                    }
                }
            }
            if (hasCtor) {
                result.add(new RoutineCodeArea.Suggestion(
                    type.simpleName() + (hasNoArgCtor ? "()" : "("),
                    type.topLevelImport()
                ));
            }
        }
    }

    private void addToolkitStaticMembers(List<RoutineCodeArea.Suggestion> result, String expr) {
        var found = toolkitIndex.findType(expr);
        if (found.isEmpty()) {
            return;
        }
        var type = found.get();
        var seen = new HashSet<String>();
        for (String nested : type.nestedSimpleNames()) {
            if (seen.add(nested)) {
                result.add(new RoutineCodeArea.Suggestion(nested, type.topLevelImport()));
            }
        }
        for (var member : type.members()) {
            if (member.kind() == ToolkitJavadocIndex.MemberKind.STATIC_METHOD
                || member.kind() == ToolkitJavadocIndex.MemberKind.FIELD_OR_CONSTANT) {
                if (seen.add(member.completionText())) {
                    result.add(new RoutineCodeArea.Suggestion(member.completionText(), type.topLevelImport()));
                }
            }
        }
    }

    private void addMembersForType(List<RoutineCodeArea.Suggestion> result, String typeName) {
        if (typeName == null || typeName.isBlank()) return;
        String canonical = typeName.strip().replace('$', '.');
        var toolkitType = toolkitIndex.findType(canonical);
        if (toolkitType.isPresent()) {
            var seen = new HashSet<String>();
            for (var member : toolkitType.get().members()) {
                if (member.kind() == ToolkitJavadocIndex.MemberKind.INSTANCE_METHOD
                    || member.kind() == ToolkitJavadocIndex.MemberKind.FIELD_OR_CONSTANT) {
                    if (seen.add(member.completionText())) {
                        result.add(new RoutineCodeArea.Suggestion(member.completionText(), null));
                    }
                }
            }
            return;
        }
        addFields(result, canonical);
    }

    private String sharedOperationType(String identifier) {
        for (String declaration : readLines(sharedOperations)) {
            var parts = declaration.strip().split("\\s+");
            if (parts.length == 2 && parts[1].equals(identifier)) {
                return parts[0];
            }
        }
        return null;
    }

    private List<TypeDTO> knownTypes() {
        var types = new LinkedHashMap<String, TypeDTO>();
        for (var operation : operationPicker.getItems()) {
            collectTypes(types, operation.inputType());
            collectTypes(types, operation.outputType());
        }
        return List.copyOf(types.values());
    }

    private static void collectTypes(Map<String, TypeDTO> types, TypeDTO type) {
        if (type == null || type.name() == null || types.containsKey(type.name())) return;
        types.put(type.name(), type);
        if (type.fields() != null) {
            for (var field : type.fields()) collectTypes(types, field.type());
        }
        collectTypes(types, type.elementType());
    }

    private static boolean sameType(String actual, String entered) {
        if (actual == null || entered == null) return false;
        String canonical = actual.replace('$', '.');
        String name = entered.strip().replace('$', '.');
        return canonical.equals(name) || ClassNames.display(canonical).equals(name)
            || canonical.endsWith("." + name);
    }

    private void addFields(List<RoutineCodeArea.Suggestion> result, String name) {
        for (TypeDTO type : knownTypes()) {
            if (sameType(type.name(), name) && type.fields() != null) {
                for (var field : type.fields()) {
                    result.add(new RoutineCodeArea.Suggestion(field.name() + "()", null));
                }
            }
        }
    }

    private void addNestedTypes(List<RoutineCodeArea.Suggestion> result, String receiver) {
        for (TypeDTO type : knownTypes()) {
            if (type.name() == null) continue;
            String display = ClassNames.display(type.name());
            int lastDot = display.lastIndexOf('.');
            if (lastDot > 0) {
                String parent = display.substring(0, lastDot);
                if (parent.equals(receiver) || parent.endsWith("." + receiver)) {
                    result.add(new RoutineCodeArea.Suggestion(display.substring(lastDot + 1), null));
                }
            }
        }
    }

    private void addEnumSuggestions(List<RoutineCodeArea.Suggestion> result, String receiver) {
        for (TypeDTO type : knownTypes()) {
            if (sameType(type.name(), receiver) && type.enumValues() != null) {
                for (String value : type.enumValues()) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
            }
        }
    }

    private static void addTypeSuggestion(List<RoutineCodeArea.Suggestion> result, String name) {
        if (name == null) return;
        String canonical = stripWildcardBound(name.strip().replace('$', '.'));
        if (!canonical.contains(".") || canonical.contains("<") || canonical.endsWith("[]")) return;
        if (!isValidQualifiedIdentifier(canonical)) return;
        String display = ClassNames.display(canonical);
        result.add(new RoutineCodeArea.Suggestion(display, topLevelImportName(canonical)));
    }

    private void openDocumentation() {
        var selected = operationPicker.getValue();
        try {
            if (selected != null) {
                Documentation.open(selected.className());
            } else {
                Documentation.open();
            }
        } catch (IOException | UnsupportedOperationException failure) {
            diagnostics.setText("Could not open Javadoc: " + failure.getMessage());
            bottomTabs.getSelectionModel().select(diagnosticsTab);
        }
    }

    private List<String> readImports() {
        return readLines(imports);
    }

    private List<String> readLines(TextArea area) {
        var lines = new ArrayList<String>();
        for (String line : area.getText().lines().toList()) {
            String trimmed = line.strip();
            if (!trimmed.isEmpty()) lines.add(trimmed);
        }
        return lines;
    }

    private RoutineSource readForm() {
        var selected = family.getValue();
        return new RoutineSource(
            className.getText().strip(),
            title.getText().strip(),
            description.getText().strip(),
            selected == null ? null : selected.className(),
            getTypeText(inputType),
            getTypeText(outputType),
            resumable.isSelected(),
            readLines(imports),
            readLines(sharedOperations),
            body.getText(),
            selected == null ? readLines(inputFields) : List.of()
        );
    }

    private void showSource(RoutineSource source) {
        setTextIfChanged(className, source.className());
        setTextIfChanged(title, source.title() == null ? "" : source.title());
        setTextIfChanged(description, source.description() == null ? "" : source.description());

        var selected = family.getItems().stream()
            .filter(item -> item.className().equals(source.family()))
            .findFirst()
            .orElse(null);

        if (!Objects.equals(family.getValue(), selected)) {
            family.setValue(selected);
        }
        setTypeTextIfChanged(inputType, selected == null ? source.inputType() : selected.inputType());
        setTypeTextIfChanged(outputType, selected == null ? source.outputType() : selected.outputType());
        if (resumable.isSelected() != source.resumable()) {
            resumable.setSelected(source.resumable());
        }
        setTextIfChanged(imports, source.imports() == null ? "" : String.join("\n", source.imports()));
        setTextIfChanged(sharedOperations, source.sharedOperations() == null ? "" : String.join("\n", source.sharedOperations()));
        setTextIfChanged(inputFields, selected == null && source.inputFields() != null ? String.join("\n", source.inputFields()) : "");
        String targetBody = source.body() == null ? "" : source.body();
        if (!body.getText().equals(targetBody)) {
            body.replaceText(targetBody);
        }
        updateContract();
        updateParameterHint();
    }

    private static void setTextIfChanged(javafx.scene.control.TextInputControl control, String text) {
        String target = text == null ? "" : text;
        if (!target.equals(control.getText())) {
            control.setText(target);
        }
    }

    private static void setTypeTextIfChanged(ComboBox<String> combo, String text) {
        String clean = text == null ? "" : text;
        if (!Objects.equals(combo.getValue(), clean)) {
            combo.setValue(clean);
        }
        if (!clean.equals(combo.getEditor().getText())) {
            combo.getEditor().setText(clean);
        }
    }

    public boolean mayClose(Runnable closeAfterResolution) {
        if (!isDirty()) return true;
        resolveClose(accepted -> {
            if (accepted) closeAfterResolution.run();
        });
        return false;
    }

    void resolveClose(Consumer<Boolean> decision) {
        if (requestInFlight) {
            diagnostics.setText("Finish the current Routine request before closing.");
            decision.accept(false);
            return;
        }
        beforeLeaving(() -> decision.accept(true), () -> decision.accept(false), () -> {
            showSource(baseline);
            updateDirty();
            decision.accept(true);
        });
    }

    private void restoreSelection() {
        changingSelection = true;
        try {
            if (activeSource == null) {
                routines.getSelectionModel().clearSelection();
            } else {
                routines.getSelectionModel().select(activeSource);
            }
        } finally {
            changingSelection = false;
        }
    }

    private boolean isLoadedInCore(RoutineSource source) {
        return source != null && source.className() != null && operationPicker.getItems().stream()
            .anyMatch(op -> source.className().equals(op.className()));
    }

    void setOnOpenInPlayground(Consumer<String> handler) {
        this.onOpenInPlayground = handler;
        boolean show = handler != null && isLoadedInCore(activeSource);
        openInPlayground.setVisible(show);
        openInPlayground.setManaged(show);
    }

    void setOnRestartCore(Runnable handler) {
        this.onRestartCore = handler;
    }

    private void presentSource(RoutineSource source) {
        activeSource = source;
        delete.setDisable(source == null);
        boolean showOpen = onOpenInPlayground != null && isLoadedInCore(source);
        openInPlayground.setVisible(showOpen);
        openInPlayground.setManaged(showOpen);
        restartCoreBtn.setVisible(false);
        restartCoreBtn.setManaged(false);
        customClassName = source != null;
        restoreSelection();
        showSource(source == null ? EMPTY : source);
        baseline = readForm();
        updateDirty();
        diagnostics.clear();
    }

    private boolean isDirty() {
        return !readForm().equals(baseline);
    }

    private void updateDirty() {
        editState.setText(isDirty() ? "● Unsaved" : "");
    }

    private void beforeLeaving(Runnable proceed) {
        beforeLeaving(proceed, () -> {});
    }

    private void beforeLeaving(Runnable proceed, Runnable cancel) {
        beforeLeaving(proceed, cancel, proceed);
    }

    private void beforeLeaving(Runnable proceed, Runnable cancel, Runnable discard) {
        if (!isDirty()) {
            proceed.run();
            return;
        }
        var saveChoice = new ButtonType("Save");
        var discardChoice = new ButtonType("Discard");
        var cancelChoice = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog = new Alert(Alert.AlertType.CONFIRMATION);
        if (getScene() != null && getScene().getWindow() != null) {
            dialog.initOwner(getScene().getWindow());
        }
        dialog.setTitle("Unsaved Routine changes");
        dialog.setHeaderText("This Routine has unsaved changes.");
        dialog.setContentText("Save the changes before leaving the editor?");
        dialog.getButtonTypes().setAll(saveChoice, discardChoice, cancelChoice);

        var decision = dialog.showAndWait().orElse(cancelChoice);
        if (decision == saveChoice) {
            save(proceed, cancel);
        } else if (decision == discardChoice) {
            discard.run();
        } else {
            cancel.run();
        }
    }

    private void refresh() {
        beforeLeaving(() -> request(client -> new LoadedData(
            client.getFamilies(),
            client.getOperations(),
            client.getRoutines()
        ), data -> applyLoadedData(data, true)));
    }

    private void applyLoadedData(LoadedData data, boolean reloadActiveForm) {
        loaded = true;
        loadedGeneration = CoreRequest.connectionGeneration();
        String selectedName = activeSource == null ? null : activeSource.className();
        String inspectedName = inspectedBuiltIn == null ? null : inspectedBuiltIn.className();
        changingSelection = true;
        try {
            family.getItems().setAll(data.families());
            operationPicker.getItems().setAll(data.operations());
            populateTypeChoices();
            updateContract();
            allRoutines.clear();
            allRoutines.addAll(data.routines());
            routines.getSelectionModel().clearSelection();
            routineItems.setAll(data.routines());

            var userRoutineClasses = new HashSet<String>();
            for (var r : data.routines()) {
                if (r.className() != null) userRoutineClasses.add(r.className());
            }
            var shipped = data.operations().stream()
                .filter(op -> !userRoutineClasses.contains(op.className()))
                .sorted(Comparator
                    .comparing(OperationDTO::advanced)
                    .thenComparing(op -> builtInCategory(op), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(op -> op.title() == null || op.title().isBlank()
                        ? ClassNames.display(op.className()) : op.title(), String.CASE_INSENSITIVE_ORDER))
                .toList();
            allBuiltIns.clear();
            allBuiltIns.addAll(shipped);
            rebuildBuiltInTree(routineFilter.getText() == null ? "" : routineFilter.getText().strip().toLowerCase(Locale.ROOT));
        } finally {
            changingSelection = false;
        }
        if (reloadActiveForm) {
            RoutineSource selected = data.routines().stream()
                .filter(item -> item.className().equals(selectedName))
                .findFirst()
                .orElse(null);
            presentSource(selected);
        } else {
            restoreSelection();
            boolean showOpen = onOpenInPlayground != null && isLoadedInCore(activeSource);
            openInPlayground.setVisible(showOpen);
            openInPlayground.setManaged(showOpen);
        }
        if (inspectedName != null) {
            OperationDTO refreshedBuiltIn = allBuiltIns.stream()
                .filter(op -> inspectedName.equals(op.className()))
                .findFirst().orElse(null);
            inspectedBuiltIn = refreshedBuiltIn;
            if (refreshedBuiltIn != null) {
                showBuiltInInspector(refreshedBuiltIn);
            } else {
                showEditorWorkspace();
            }
        }
    }

    private void rebuildBuiltInTree(String needle) {
        boolean filtering = needle != null && !needle.isEmpty();
        var primaryByGroup = new LinkedHashMap<String, List<OperationDTO>>();
        var advancedList = new ArrayList<OperationDTO>();
        for (OperationDTO op : allBuiltIns) {
            if (filtering) {
                String t = op.title() == null ? "" : op.title().toLowerCase(Locale.ROOT);
                String c = op.className() == null ? "" : op.className().toLowerCase(Locale.ROOT);
                String d = op.description() == null ? "" : op.description().toLowerCase(Locale.ROOT);
                String cat = op.category() == null ? "" : op.category().toLowerCase(Locale.ROOT);
                if (!t.contains(needle) && !c.contains(needle) && !d.contains(needle) && !cat.contains(needle)) {
                    continue;
                }
            }
            if (op.advanced()) {
                advancedList.add(op);
            } else {
                primaryByGroup.computeIfAbsent(builtInCategory(op), ignored -> new ArrayList<>()).add(op);
            }
        }

        builtInRoot.getChildren().clear();
        for (var entry : primaryByGroup.entrySet()) {
            var groupItem = new TreeItem<Object>(new BuiltInCategory(entry.getKey(), entry.getValue().size(), false));
            groupItem.setExpanded(true);
            for (OperationDTO op : entry.getValue()) {
                groupItem.getChildren().add(new TreeItem<Object>(op));
            }
            builtInRoot.getChildren().add(groupItem);
        }
        if (!advancedList.isEmpty()) {
            var advItem = new TreeItem<Object>(new BuiltInCategory("Advanced building blocks", advancedList.size(), true));
            advItem.setExpanded(filtering);
            for (OperationDTO op : advancedList) {
                advItem.getChildren().add(new TreeItem<Object>(op));
            }
            builtInRoot.getChildren().add(advItem);
        }
    }

    private static String builtInCategory(OperationDTO op) {
        if (op.category() != null && !op.category().isBlank()) {
            return op.category().strip();
        }
        if (op.families() != null && !op.families().isEmpty()) {
            return OperationInput.humanizeFieldName(ClassNames.display(op.families().getFirst()));
        }
        return "General";
    }

    private static boolean isShippedRoutine(OperationDTO op) {
        return op != null && op.routine();
    }

    private void showEditorWorkspace() {
        if (rightHost.getCenter() != editorWorkspace) {
            rightHost.setCenter(editorWorkspace);
        }
    }

    private void showBuiltInInspector(OperationDTO op) {
        String displayTitle = op.title() != null && !op.title().isBlank()
            ? op.title() : ClassNames.display(op.className());
        boolean shippedRoutine = isShippedRoutine(op);

        var heading = new Label(displayTitle);
        heading.getStyleClass().add("dashboard-heading");

        var badge = new Label(shippedRoutine ? "Shipped Routine (built-in)" : "Built-in Operation");
        badge.getStyleClass().addAll("result-summary-badge", "badge-neutral");

        var explain = new Label(
            "Routines and Operations share the exact same execution contract in escorIA. "
                + "Built-in implementations ship compiled with escorIA so they are read-only here: "
                + "run them directly in Playground, assign them to Triggers in Configuration, or "
                + "compose them into your own editable Routine."
        );
        explain.getStyleClass().add("dashboard-muted");
        explain.setWrapText(true);

        var descText = op.description() == null || op.description().isBlank()
            ? "No description provided." : op.description();
        var desc = new Label(descText);
        desc.setWrapText(true);

        var details = new GridPane();
        details.setHgap(12);
        details.setVgap(6);
        details.addRow(0, boldMeta("Class"), new Label(op.className()));
        details.addRow(1, boldMeta("Input"), new Label(op.inputType() == null ? "Void" : ClassNames.display(op.inputType().name())));
        details.addRow(2, boldMeta("Output"), new Label(op.outputType() == null ? "Void" : ClassNames.display(op.outputType().name())));
        if (op.families() != null && !op.families().isEmpty()) {
            String fams = String.join(", ", op.families().stream().map(ClassNames::display).toList());
            details.addRow(3, boldMeta("Families"), new Label(fams));
        }

        var snippet = new TextArea(operationCallSnippet(op));
        snippet.setEditable(false);
        snippet.setPrefRowCount(3);
        snippet.getStyleClass().add("routine-mono-area");

        var runBtn = new Button("Run in Playground");
        runBtn.getStyleClass().add("primary-action");
        runBtn.setMinWidth(Region.USE_PREF_SIZE);
        runBtn.setDisable(onOpenInPlayground == null);
        runBtn.setOnAction(e -> {
            if (onOpenInPlayground != null) onOpenInPlayground.accept(op.className());
        });

        var composeNewBtn = new Button("Compose into new Routine");
        composeNewBtn.setMinWidth(Region.USE_PREF_SIZE);
        composeNewBtn.setOnAction(e -> beforeLeaving(() -> {
            changingSelection = true;
            try {
                builtIns.getSelectionModel().clearSelection();
            } finally {
                changingSelection = false;
            }
            inspectedBuiltIn = null;
            showEditorWorkspace();
            presentSource(null);
            operationPicker.setValue(op);
            insertSelectedOperationCall();
        }));

        var insertDraftBtn = new Button("Insert call into current draft");
        insertDraftBtn.setMinWidth(Region.USE_PREF_SIZE);
        insertDraftBtn.setOnAction(e -> {
            changingSelection = true;
            try {
                builtIns.getSelectionModel().clearSelection();
            } finally {
                changingSelection = false;
            }
            inspectedBuiltIn = null;
            showEditorWorkspace();
            operationPicker.setValue(op);
            insertSelectedOperationCall();
        });

        var actions = new javafx.scene.layout.FlowPane(8, 6, runBtn, composeNewBtn, insertDraftBtn);
        var headerRow = new HBox(10, heading, badge);
        headerRow.setAlignment(Pos.CENTER_LEFT);

        var card = new VBox(
            12,
            headerRow,
            explain,
            desc,
            details,
            boldMeta("How to call from a custom Routine"),
            snippet,
            actions
        );
        card.getStyleClass().add("routine-card");
        card.setPadding(new Insets(14));

        var scroll = new javafx.scene.control.ScrollPane(card);
        scroll.setFitToWidth(true);
        rightHost.setCenter(scroll);
    }

    private static Label boldMeta(String text) {
        var label = new Label(text);
        label.setStyle("-fx-font-weight: 600;");
        label.setMinWidth(Region.USE_PREF_SIZE);
        return label;
    }

    private void save() {
        save(null);
    }

    private void save(Runnable afterSave) {
        save(afterSave, () -> {});
    }

    private void save(Runnable afterSave, Runnable onFailure) {
        var source = readForm();
        if (source.className().isBlank()) {
            diagnostics.setText("Cannot save: enter a Title first.");
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            title.requestFocus();
            onFailure.run();
            return;
        }
        request(client -> {
            client.saveRoutine(source);
            return source;
        }, saved -> {
            showSaved(saved);
            diagnostics.setText("Saved.");
            if (afterSave != null) afterSave.run();
        }, onFailure);
    }

    private void compile() {
        var source = readForm();
        String validation = headerValidationError();
        if (!validation.isEmpty()) {
            diagnostics.setText("Cannot compile: " + validation);
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            if (source.className().isBlank()) title.requestFocus();
            else if (source.inputType().isBlank() && source.inputFields().isEmpty()) inputType.requestFocus();
            else if (source.outputType().isBlank()) outputType.requestFocus();
            return;
        }

        request(client -> client.compileRoutine(source), result -> {
            showSaved(source);
            String messages = String.join("\n\n", result.diagnostics());
            boolean showRestart = result.successful() && onRestartCore != null;
            restartCoreBtn.setVisible(showRestart);
            restartCoreBtn.setManaged(showRestart);
            boolean showOpen = onOpenInPlayground != null && isLoadedInCore(activeSource);
            openInPlayground.setVisible(showOpen);
            openInPlayground.setManaged(showOpen);
            var matcher = Pattern.compile("(?m)^Body line (\\d+), column (\\d+):").matcher(messages);
            boolean hasBodyLine = matcher.find();
            diagnostics.setText(compilationDiagnostics(result.successful(), messages));
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            if (!result.successful() && hasBodyLine) {
                int line = Integer.parseInt(matcher.group(1));
                int column = Integer.parseInt(matcher.group(2));
                int offset = 0;
                String[] lines = body.getText().split("\\n", -1);
                for (int i = 0; i < Math.min(line - 1, lines.length); i++) {
                    offset += lines[i].length() + 1;
                }
                if (line > 0 && line <= lines.length) {
                    body.moveTo(Math.min(offset + Math.max(0, column - 1), offset + lines[line - 1].length()));
                    body.requestFollowCaret();
                    body.requestFocus();
                }
            }
        });
    }

    private void deleteRoutine() {
        var source = activeSource;
        if (source == null || requestInFlight) return;

        String name = source.title().isBlank() ? source.className() : source.title();
        var deleteChoice = new ButtonType("Delete");
        var dialog = new Alert(Alert.AlertType.CONFIRMATION);
        if (getScene() != null && getScene().getWindow() != null) {
            dialog.initOwner(getScene().getWindow());
        }
        dialog.setTitle("Delete Routine");
        dialog.setHeaderText("Delete " + name + "?");
        String changes = isDirty() ? " Unsaved changes to this Routine will also be lost." : "";
        dialog.setContentText(
            "The saved source and compiled files will be removed." + changes
                + "\n\nRun history will remain. A loaded copy can still run until Core restarts. "
                + "After restart, Routines that call it may fail."
        );
        dialog.getButtonTypes().setAll(deleteChoice, ButtonType.CANCEL);
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) != deleteChoice) return;

        request(client -> {
            client.deleteRoutine(source.className());
            return source.className();
        }, deletedName -> {
            changingSelection = true;
            try {
                allRoutines.removeIf(item -> item.className().equals(deletedName));
                routineItems.setAll(allRoutines);
            } finally {
                changingSelection = false;
            }
            presentSource(null);
            diagnostics.setText("Deleted " + name + ". Restart Core if it is still listed in Playground.");
            bottomTabs.getSelectionModel().select(diagnosticsTab);
        });
    }

    private void showSaved(RoutineSource source) {
        changingSelection = true;
        try {
            allRoutines.removeIf(item -> item.className().equals(source.className()));
            allRoutines.add(source);
            allRoutines.sort(Comparator.comparing(RoutineSource::className));
            routines.getSelectionModel().clearSelection();
            routineItems.setAll(allRoutines);
        } finally {
            changingSelection = false;
        }
        presentSource(source);
    }

    static String compilationDiagnostics(boolean successful, String messages) {
        String status = successful
            ? "Compiled! Restart Core to run this Routine in Playground."
            : "Compilation failed (draft saved).";
        return messages == null || messages.isBlank()
            ? status : status + "\n\n--- Compiler output ---\n" + messages;
    }

    private <T> void request(CoreRequest.Request<T> action, Consumer<T> onSuccess) {
        request(action, onSuccess, () -> {});
    }

    private <T> void request(CoreRequest.Request<T> action, Consumer<T> onSuccess, Runnable onFailure) {
        var task = CoreRequest.createInspection(action);
        requestInFlight = true;
        setDisable(true);
        task.setOnSucceeded(event -> {
            requestInFlight = false;
            setDisable(false);
            onSuccess.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            requestInFlight = false;
            setDisable(false);
            diagnostics.setText("Request failed: " + task.getException().getMessage());
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            onFailure.run();
        });
        CoreRequest.execute(task);
    }

    // --- Package-private testability seams ---

    void populateForTest(
        List<FamilyDTO> families,
        List<OperationDTO> operations,
        List<RoutineSource> routinesList
    ) {
        loaded = true;
        changingSelection = true;
        try {
            family.getItems().setAll(families == null ? List.of() : families);
            operationPicker.getItems().setAll(operations == null ? List.of() : operations);
            populateTypeChoices();
            allRoutines.clear();
            if (routinesList != null) {
                allRoutines.addAll(routinesList);
            }
            routines.getSelectionModel().clearSelection();
            routineItems.setAll(allRoutines);
        } finally {
            changingSelection = false;
        }
        presentSource(null);
    }

    List<RoutineCodeArea.Suggestion> suggestionsForTest() {
        return editorSuggestions();
    }

    List<ToolkitJavadocIndex.ToolkitType> toolkitTypesForTest() {
        return List.copyOf(toolkitItems);
    }

    void insertToolkitTypeForTest(String qualifiedOrSimple) {
        ToolkitJavadocIndex.ToolkitType match = toolkitIndex.findType(qualifiedOrSimple)
            .orElseThrow(() -> new IllegalArgumentException("Unknown toolkit type: " + qualifiedOrSimple));
        insertToolkitType(match);
    }

    void showSavedForTest(RoutineSource source) {
        showSaved(source);
    }

    RoutineCodeArea bodyArea() {
        return body;
    }

    String importsText() {
        return imports.getText();
    }

    TabPane bottomTabs() {
        return bottomTabs;
    }

    TextField classNameField() {
        return className;
    }

    TextField titleField() {
        return title;
    }

    ComboBox<String> inputTypeCombo() {
        return inputType;
    }

    ComboBox<String> outputTypeCombo() {
        return outputType;
    }

    ComboBox<OperationDTO> operationPicker() {
        return operationPicker;
    }

    TextArea sharedOperationsArea() {
        return sharedOperations;
    }

    TextArea inputFieldsArea() {
        return inputFields;
    }

    TextArea diagnosticsArea() {
        return diagnostics;
    }

    TextArea contractArea() {
        return contract;
    }

    CheckBox resumableCheckBox() {
        return resumable;
    }
}
