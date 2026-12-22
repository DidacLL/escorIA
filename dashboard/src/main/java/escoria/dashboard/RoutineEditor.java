package escoria.dashboard;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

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

    private static final RoutineSource EMPTY = new RoutineSource(
        "", "", "", null, "", "", false, List.of(), List.of(), ""
    );

    private static final String BODY_PLACEHOLDER = """
        // Write plain Java instructions for what this Routine should do.
        //
        //   • Read what was passed in with `input`
        //   • Type `@` to find and insert an Operation by its name
        //   • Click "Template" or "Insert call" above to start faster
        //   • Finish with `return` to send back the result""";

    private final List<RoutineSource> allRoutines = new ArrayList<>();
    private final javafx.collections.ObservableList<RoutineSource> routineItems = FXCollections.observableArrayList();
    private final FilteredList<RoutineSource> filteredRoutines = new FilteredList<>(routineItems, r -> true);
    private final TextField routineFilter = new TextField();
    private final ListView<RoutineSource> routines = new ListView<>(filteredRoutines);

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

    private final Label editState = new Label();
    private final Button delete = new Button("Delete");
    private final KeyBindings keyBindings;
    private RoutineSource baseline = EMPTY;
    private RoutineSource activeSource;
    private boolean changingSelection;
    private boolean customClassName;
    private boolean updatingClassName;
    private boolean requestInFlight;
    private boolean loaded;

    public RoutineEditor() {
        this(new KeyBindings());
    }

    RoutineEditor(KeyBindings keyBindings) {
        this.keyBindings = keyBindings == null ? new KeyBindings() : keyBindings;
        getStylesheets().add(RoutineEditor.class.getResource("routine-editor.css").toExternalForm());
        getStyleClass().add("routine-editor");

        applyShortcuts();
        this.keyBindings.addListener(this::applyShortcuts);
        body.setHeaderValidation(this::headerValidationError);
        body.setKnownClassNames(this::knownOperationClassNames);
        body.setCaretHintUpdater(this::updateParameterHint);
        body.setOnSave(this::save);

        // --- Sidebar ---
        routineFilter.setPromptText("Search…");
        routineFilter.textProperty().addListener((o, prev, value) -> {
            String needle = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
            filteredRoutines.setPredicate(src -> {
                if (needle.isEmpty()) return true;
                String t = src.title() == null ? "" : src.title().toLowerCase(Locale.ROOT);
                String c = src.className() == null ? "" : src.className().toLowerCase(Locale.ROOT);
                return t.contains(needle) || c.contains(needle);
            });
        });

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
                if (changingSelection || source == activeSource) return;
                restoreSelection();
                if (source != null) beforeLeaving(() -> presentSource(source));
            }
        );

        var create = new Button("+ New");
        create.setMinWidth(Region.USE_PREF_SIZE);
        create.setOnAction(event -> beforeLeaving(() -> presentSource(null)));

        var refresh = new Button("Refresh");
        refresh.setMinWidth(Region.USE_PREF_SIZE);
        refresh.setOnAction(event -> refresh());

        var sidebarTitle = new Label("Routines");
        sidebarTitle.getStyleClass().add("routine-heading");
        var listButtons = new HBox(6, create, refresh);
        var sidebar = new VBox(8, sidebarTitle, listButtons, routineFilter, routines);
        sidebar.getStyleClass().add("routine-sidebar");
        sidebar.setMinWidth(180);
        VBox.setVgrow(routines, Priority.ALWAYS);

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
            }
            updateContract();
            body.recheck();
        });
        inputType.disableProperty().bind(family.valueProperty().isNotNull());
        outputType.disableProperty().bind(family.valueProperty().isNotNull());

        var clearFamily = new Button("Clear");
        clearFamily.setMinWidth(Region.USE_PREF_SIZE);
        clearFamily.setOnAction(event -> family.setValue(null));

        var mainGrid = new GridPane();
        mainGrid.setHgap(10);
        mainGrid.setVgap(8);
        var m0 = new ColumnConstraints();
        m0.setPercentWidth(34);
        var m1 = new ColumnConstraints();
        m1.setPercentWidth(33);
        var m2 = new ColumnConstraints();
        m2.setPercentWidth(33);
        mainGrid.getColumnConstraints().addAll(m0, m1, m2);

        mainGrid.add(field("Title *", "Name for this Routine, e.g. Summarize notes. Used for display, @name insertion, and auto-generating the Java class name.", title), 0, 0, 3, 1);

        mainGrid.add(field("Family", "Optional group of interchangeable Operations. Picking one automatically fills Input and Output for you.", new HBox(4, family, clearFamily)), 0, 1);
        mainGrid.add(field("Input type *", "What this Routine receives when it runs, e.g. String.", inputType), 1, 1);
        mainGrid.add(field("Output type *", "What this Routine returns when it finishes, e.g. String.", outputType), 2, 1);

        // --- Collapsed Advanced / Optional section ---
        imports.setPrefRowCount(2);
        imports.setMinHeight(48);
        imports.getStyleClass().add("routine-mono-area");
        imports.setPromptText("One fully qualified class per line (auto-added when inserting Operations)");

        sharedOperations.setPrefRowCount(2);
        sharedOperations.setMinHeight(48);
        sharedOperations.getStyleClass().add("routine-mono-area");
        sharedOperations.setPromptText("e.g. OnnxTextEncode encoder");

        var advGrid = new GridPane();
        advGrid.setHgap(10);
        advGrid.setVgap(8);
        var a0 = new ColumnConstraints();
        a0.setPercentWidth(50);
        var a1 = new ColumnConstraints();
        a1.setPercentWidth(50);
        advGrid.getColumnConstraints().addAll(a0, a1);

        var resumableRow = new HBox(6,
            resumable,
            new Label("Resumable"),
            helpBadge("Let this Routine pick up where it left off after a restart using checkpoint(value).")
        );
        resumableRow.setAlignment(Pos.CENTER_LEFT);

        advGrid.add(field("Class name", "Automatically generated from Title. Only edit if you need a specific Java identifier.", className), 0, 0);
        advGrid.add(field("Description", "Short note explaining what this Routine does.", description), 1, 0);
        advGrid.add(resumableRow, 0, 1, 2, 1);
        advGrid.add(field("Imports", "Extra Java classes this Routine needs. Added automatically when you insert an Operation.", imports), 0, 2);
        advGrid.add(field("Shared Operations", "Only needed for heavy Operations (like loaded AI models) you want to keep ready in memory instead of loading each time.\nFormat: <Type> <name>", sharedOperations), 1, 2);

        advancedPane = new TitledPane("Advanced (optional)", advGrid);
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

        var toolbar = new HBox(8,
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

        delete.setMinWidth(Region.USE_PREF_SIZE);
        delete.setDisable(true);
        delete.setOnAction(event -> deleteRoutine());

        editState.setStyle("-fx-text-fill: #9a6700; -fx-font-size: 12px;");
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        var footerBar = new HBox(10, save, compile, editState, spacer, syntaxStatus, delete);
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
        bottomTabs.getTabs().addAll(diagnosticsTab, contractTab);
        bottomTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        bottomTabs.setMinHeight(0);

        var editorSplit = new SplitPane(editorCard, bottomTabs);
        editorSplit.setOrientation(Orientation.VERTICAL);
        editorSplit.setDividerPositions(0.74);
        editorSplit.setMinWidth(0);

        var rightPane = new VBox(8, headerCard, editorSplit);
        rightPane.setMinWidth(0);
        VBox.setVgrow(editorSplit, Priority.ALWAYS);

        var split = new SplitPane(sidebar, rightPane);
        split.setDividerPositions(0.21);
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
        inputType.getEditor().textProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateParameterHint(); body.recheck(); });
        outputType.getEditor().textProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateParameterHint(); body.recheck(); });
        inputType.valueProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateParameterHint(); body.recheck(); });
        outputType.valueProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateParameterHint(); body.recheck(); });
        description.textProperty().addListener((o, a, b) -> updateAdvancedTitle());
        resumable.selectedProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateAdvancedTitle(); body.recheck(); });
        operationPicker.valueProperty().addListener((o, a, b) -> updateContract());
        imports.textProperty().addListener((o, a, b) -> { updateDirty(); updateAdvancedTitle(); });
        sharedOperations.textProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateAdvancedTitle(); });
        body.textProperty().addListener((o, a, b) -> updateDirty());

        updateDirty();
        updateAdvancedTitle();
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

    private MenuButton buildTemplateMenu() {
        var menu = new MenuButton("Template");
        menu.setMinWidth(Region.USE_PREF_SIZE);
        menu.setTooltip(new Tooltip("Insert a starter Java snippet into the body."));

        menu.getItems().addAll(
            templateItem("Pass-through (return input)", () -> "return input;\n"),
            templateItem("Run an Operation", () -> {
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
            templateItem("Emit intermediate output", () ->
                "output.accept(input);\nreturn input;\n"),
            templateItem("Ask owner & notify", () ->
                "core.notifyOwner(\"Working...\");\nString answer = core.askOwner(\"Proceed?\");\nreturn answer;\n"),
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

    private String operationCallSnippet(OperationDTO op) {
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

    private String uniqueVarName(String opDisplay) {
        String simple = opDisplay.contains(".")
            ? opDisplay.substring(opDisplay.lastIndexOf('.') + 1)
            : opDisplay;
        String base = simple.isEmpty() ? "result"
            : Character.toLowerCase(simple.charAt(0)) + simple.substring(1) + "Result";
        String bodyText = body.getText();
        if (!Pattern.compile("\b" + Pattern.quote(base) + "\b").matcher(bodyText).find()) {
            return base;
        }
        for (int i = 2; i < 100; i++) {
            String candidate = base + i;
            if (!Pattern.compile("\b" + Pattern.quote(candidate) + "\b").matcher(bodyText).find()) {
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
        var summary = new ArrayList<String>();
        if (resumable.isSelected()) summary.add("Resumable");
        int importCount = readLines(imports).size();
        if (importCount > 0) summary.add(importCount + (importCount == 1 ? " import" : " imports"));
        int sharedCount = readLines(sharedOperations).size();
        if (sharedCount > 0) summary.add(sharedCount + " shared");
        if (!description.getText().isBlank()) summary.add("description");
        advancedPane.setText(summary.isEmpty()
            ? "Advanced (optional)"
            : "Advanced — " + String.join(", ", summary));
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

    private String headerValidationError() {
        String name = className.getText().strip();
        if (name.isBlank()) {
            return "Enter a Title.";
        }
        if (activeSource == null) {
            for (var existing : allRoutines) {
                if (existing.className() != null && existing.className().equalsIgnoreCase(name)) {
                    return "A Routine named '" + existing.className() + "' already exists — pick a different Title.";
                }
            }
        }
        if (family.getValue() == null
            && (getTypeText(inputType).isBlank() || getTypeText(outputType).isBlank())) {
            return "Select a Family, or enter both Input type and Output type.";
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
        if (!loaded) {
            refresh();
        }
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
        String input = selectedFamily == null ? getTypeText(inputType) : selectedFamily.inputType();
        String output = selectedFamily == null ? getTypeText(outputType) : selectedFamily.outputType();

        lines.append("execute signature:\n  ")
            .append(output.isBlank() ? "<Output>" : ClassNames.display(output)).append(" execute(")
            .append(input.isBlank() ? "<Input>" : ClassNames.display(input)).append(" input, Consumer<")
            .append(output.isBlank() ? "<Output>" : ClassNames.display(output)).append("> output)\n\n")
            .append("Helpers:\n")
            .append("  core.run(Op.class, input).await()\n")
            .append("  output.accept(value)\n")
            .append("  core.askOwner(message)\n")
            .append("  core.notifyOwner(message)\n");
        if (resumable.isSelected()) {
            lines.append("  checkpoint(values...)\n");
        }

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

    private void addSelectedOperationImport() {
        var operation = operationPicker.getValue();
        if (operation == null) return;
        var updated = new LinkedHashSet<>(readImports());
        String opImport = operation.className().replace('$', '.');
        if (opImport.contains(".")) {
            updated.add(opImport);
        }
        addImportableType(updated, operation.inputType());
        addImportableType(updated, operation.outputType());
        imports.setText(String.join("\n", updated));
    }

    private static void addImportableType(LinkedHashSet<String> target, TypeDTO type) {
        if (type == null) return;
        String name = type.elementType() != null
            ? stripArraySuffix(type.elementType().name())
            : stripArraySuffix(type.name());
        if (name.contains(".") && !name.startsWith("java.lang.") && !name.contains("<")) {
            target.add(name);
        }
    }

    private static String stripArraySuffix(String name) {
        while (name.endsWith("[]")) {
            name = name.substring(0, name.length() - 2);
        }
        return name;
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
        int start = canonical.length() - display.length();
        int nested = display.indexOf('.');
        String importName = canonical.contains(".")
            ? (nested < 0 ? canonical : canonical.substring(0, start) + display.substring(0, nested))
            : null;
        target.putIfAbsent(canonical, new RoutineCodeArea.TitleEntry(title.strip(), display, importName));
    }

    private void addEditorImport(String name) {
        if (name == null || !name.contains(".") || name.startsWith("java.lang.")) return;
        var values = new LinkedHashSet<>(readImports());
        values.add(name.replace('$', '.'));
        imports.setText(String.join("\n", values));
    }

    private List<RoutineCodeArea.Suggestion> editorSuggestions() {
        var result = new ArrayList<RoutineCodeArea.Suggestion>();
        String before = body.getText().substring(0, body.getCaretPosition());
        int prefix = before.length();
        while (prefix > 0 && Character.isJavaIdentifierPart(before.charAt(prefix - 1))) prefix--;
        String context = before.substring(0, prefix);

        if (context.endsWith("core.")) {
            for (String value : List.of("run(", "askOwner(", "notifyOwner(")) {
                result.add(new RoutineCodeArea.Suggestion(value, null));
            }
        } else if (context.endsWith("output.")) {
            result.add(new RoutineCodeArea.Suggestion("accept(", null));
        } else if (Pattern.compile("(?s).*\\bcore\\s*\\.\\s*run\\s*\\(\\s*$").matcher(context).matches()) {
            for (var operation : operationPicker.getItems()) {
                String canonical = operation.className().replace('$', '.');
                result.add(new RoutineCodeArea.Suggestion(ClassNames.display(canonical) + ".class", canonical));
            }
            for (var item : family.getItems()) {
                String canonical = item.className().replace('$', '.');
                result.add(new RoutineCodeArea.Suggestion(ClassNames.display(canonical) + ".class", canonical));
            }
        } else if (Pattern.compile("(?s).*\\bnew\\s+$").matcher(context).matches()) {
            for (TypeDTO type : knownTypes()) {
                if (type.fields() == null || type.fields().isEmpty()) continue;
                String canonical = type.name().replace('$', '.');
                String display = ClassNames.display(canonical);
                int start = canonical.length() - display.length();
                int nested = display.indexOf('.');
                String importName = canonical.contains(".")
                    ? (nested < 0 ? canonical : canonical.substring(0, start) + display.substring(0, nested))
                    : null;
                result.add(new RoutineCodeArea.Suggestion(constructorSkeleton(type).substring(4), importName));
            }
        } else if (context.endsWith(".")) {
            String receiver = memberReceiver(context);
            if ("input".equals(receiver)) addFields(result, getTypeText(inputType));
            if (isRunReceiver(context, receiver)) {
                result.add(new RoutineCodeArea.Suggestion("await()", null));
            }
            if (!receiver.isEmpty()) {
                for (TypeDTO type : knownTypes()) {
                    if (hasDeclaredType(before, receiver, type.name())) {
                        addFields(result, type.name());
                    }
                }
                addNestedTypes(result, receiver);
            }
            addEnumSuggestions(result, context);
        } else {
            for (var operation : operationPicker.getItems()) addTypeSuggestion(result, operation.className());
            for (var item : family.getItems()) addTypeSuggestion(result, item.className());
            for (TypeDTO type : knownTypes()) {
                addTypeSuggestion(result, type.name());
                if (type.fields() != null && !type.fields().isEmpty()) {
                    String canonical = type.name().replace('$', '.');
                    String display = ClassNames.display(canonical);
                    int start = canonical.length() - display.length();
                    int nested = display.indexOf('.');
                    String importName = canonical.contains(".")
                        ? (nested < 0 ? canonical : canonical.substring(0, start) + display.substring(0, nested))
                        : null;
                    result.add(new RoutineCodeArea.Suggestion(constructorSkeleton(type), importName));
                }
            }
            for (String value : List.of("core", "input", "output")) {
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
        }
        return result;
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

    private static String memberReceiver(String context) {
        int end = context.length() - 1;
        int start = end;
        while (start > 0 && Character.isJavaIdentifierPart(context.charAt(start - 1))) start--;
        return context.substring(start, end);
    }

    private static boolean sameType(String actual, String entered) {
        if (actual == null || entered == null) return false;
        String canonical = actual.replace('$', '.');
        String name = entered.strip().replace('$', '.');
        return canonical.equals(name) || ClassNames.display(canonical).equals(name)
            || canonical.endsWith("." + name);
    }

    private static boolean hasDeclaredType(String source, String variable, String type) {
        if (type == null || type.isBlank()) return false;
        String canonical = type.strip().replace('$', '.');
        String simple = canonical.substring(canonical.lastIndexOf('.') + 1);
        String types = "(?:" + Pattern.quote(canonical) + "|"
            + Pattern.quote(simple) + "|"
            + Pattern.quote(ClassNames.display(canonical)) + ")";
        String variableName = Pattern.quote(variable);
        return Pattern.compile("(?<![\\w.$])" + types + "\\s+" + variableName + "\\b").matcher(source).find()
            || Pattern.compile("\\bvar\\s+" + variableName + "\\s*=\\s*new\\s+" + types + "\\s*\\(").matcher(source).find();
    }

    private static boolean isRunReceiver(String source, String receiver) {
        if (source.matches("(?s).*\\bcore\\s*\\.\\s*run\\s*\\([^;]*\\)\\s*\\.$")) return true;
        if (receiver.isEmpty()) return false;
        if (hasDeclaredType(source, receiver, "escoria.core.Run")) return true;
        String variable = Pattern.quote(receiver);
        return Pattern.compile("\\bvar\\s+" + variable + "\\s*=\\s*core\\s*\\.\\s*run\\s*\\(").matcher(source).find();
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

    private void addEnumSuggestions(List<RoutineCodeArea.Suggestion> result, String context) {
        String name = memberReceiver(context);
        for (TypeDTO type : knownTypes()) {
            if (sameType(type.name(), name) && type.enumValues() != null) {
                for (String value : type.enumValues()) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
            }
        }
    }

    private static void addTypeSuggestion(List<RoutineCodeArea.Suggestion> result, String name) {
        if (name == null || !name.contains(".") || name.contains("<") || name.endsWith("[]")) return;
        String canonical = name.replace('$', '.');
        String display = ClassNames.display(canonical);
        int start = canonical.length() - display.length();
        int nested = display.indexOf('.');
        String importName = nested < 0 ? canonical : canonical.substring(0, start) + display.substring(0, nested);
        result.add(new RoutineCodeArea.Suggestion(display, importName));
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
            diagnostics.setText(failure.getMessage());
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
            body.getText()
        );
    }

    private void showSource(RoutineSource source) {
        className.setText(source.className());
        title.setText(source.title() == null ? "" : source.title());
        description.setText(source.description() == null ? "" : source.description());

        var selected = family.getItems().stream()
            .filter(item -> item.className().equals(source.family()))
            .findFirst()
            .orElse(null);

        family.setValue(selected);
        setTypeText(inputType, selected == null ? source.inputType() : selected.inputType());
        setTypeText(outputType, selected == null ? source.outputType() : selected.outputType());
        resumable.setSelected(source.resumable());
        imports.setText(source.imports() == null ? "" : String.join("\n", source.imports()));
        sharedOperations.setText(source.sharedOperations() == null ? "" : String.join("\n", source.sharedOperations()));
        body.replaceText(source.body() == null ? "" : source.body());
        updateContract();
        updateParameterHint();
    }

    public boolean mayClose(Runnable closeAfterResolution) {
        if (!isDirty()) return true;
        if (requestInFlight) {
            diagnostics.setText("Finish the current Routine request before closing.");
            return false;
        }
        beforeLeaving(closeAfterResolution);
        return false;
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

    private void presentSource(RoutineSource source) {
        activeSource = source;
        delete.setDisable(source == null);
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
        if (!isDirty()) {
            proceed.run();
            return;
        }
        var saveChoice = new ButtonType("Save");
        var discardChoice = new ButtonType("Discard");
        var cancelChoice = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog = new Alert(Alert.AlertType.CONFIRMATION);
        dialog.setTitle("Unsaved Routine changes");
        dialog.setHeaderText("This Routine has unsaved changes.");
        dialog.setContentText("Save the changes before leaving the editor?");
        dialog.getButtonTypes().setAll(saveChoice, discardChoice, cancelChoice);

        var decision = dialog.showAndWait().orElse(cancelChoice);
        if (decision == saveChoice) {
            save(proceed);
        } else if (decision == discardChoice) {
            proceed.run();
        }
    }

    private void refresh() {
        beforeLeaving(() -> request(client -> new LoadedData(
            client.getFamilies(),
            client.getOperations(),
            client.getRoutines()
        ), data -> {
            loaded = true;
            String selectedName = activeSource == null ? null : activeSource.className();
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
            } finally {
                changingSelection = false;
            }
            RoutineSource selected = data.routines().stream()
                .filter(item -> item.className().equals(selectedName))
                .findFirst()
                .orElse(null);
            presentSource(selected);
        }));
    }

    private void save() {
        save(null);
    }

    private void save(Runnable afterSave) {
        var source = readForm();
        if (source.className().isBlank()) {
            diagnostics.setText("Cannot save: enter a Title first.");
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            title.requestFocus();
            return;
        }
        request(client -> {
            client.saveRoutine(source);
            return source;
        }, saved -> {
            showSaved(saved);
            diagnostics.setText("Saved.");
            if (afterSave != null) afterSave.run();
        });
    }

    private void compile() {
        var source = readForm();
        String validation = headerValidationError();
        if (!validation.isEmpty()) {
            diagnostics.setText("Cannot compile: " + validation);
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            if (source.className().isBlank()) title.requestFocus();
            else if (source.inputType().isBlank()) inputType.requestFocus();
            else if (source.outputType().isBlank()) outputType.requestFocus();
            return;
        }

        request(client -> client.compileRoutine(source), result -> {
            showSaved(source);
            String messages = String.join("\n\n", result.diagnostics());
            String status = result.successful()
                ? "Compiled! Restart Core to run this Routine in Playground."
                : "Compilation failed (draft saved).";
            var matcher = Pattern.compile("(?m)^Body line (\\d+), column (\\d+):").matcher(messages);
            boolean hasBodyLine = matcher.find();
            String summary = !result.successful() ? friendlyCompilerSummary(messages) : "";
            String note = !result.successful() && !messages.isEmpty() && !hasBodyLine && summary.isEmpty()
                ? "\n\nCheck the Title/Class name, Input/Output types, and Imports (under Advanced) for the issue shown below."
                : "";
            diagnostics.setText(status + summary + note + (messages.isEmpty() ? "" : "\n\n--- Compiler output ---\n" + messages));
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
        dialog.initOwner(getScene().getWindow());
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

    static String friendlyCompilerSummary(String messages) {
        if (messages == null || messages.isBlank()) return "";
        var hints = new ArrayList<String>();
        if (messages.contains("cannot find symbol")) {
            hints.add("• A name wasn't recognized — check spelling, or add the missing import under Advanced.");
        }
        if (messages.contains("incompatible types")) {
            hints.add("• A value has the wrong type — check the Operation's expected input or this Routine's return type.");
        }
        if (messages.contains("missing return statement")) {
            hints.add("• Add a `return <value>;` statement at the end of your instructions.");
        }
        if (messages.contains("is already defined")) {
            hints.add("• A variable with that name already exists — rename one of them.");
        }
        if (messages.contains("';' expected")) {
            hints.add("• A statement is missing a semicolon (`;`) at the end.");
        }
        if (hints.isEmpty()) return "";
        return "\n\nQuick hint:\n" + String.join("\n", hints);
    }

    private <T> void request(CoreRequest.Request<T> action, Consumer<T> onSuccess) {
        var task = CoreRequest.create(action);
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
        });
        var thread = new Thread(task, "Routine editor request");
        thread.setDaemon(true);
        thread.start();
    }
}
