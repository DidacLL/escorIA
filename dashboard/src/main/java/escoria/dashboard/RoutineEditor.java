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
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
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

    private final List<RoutineSource> allRoutines = new ArrayList<>();
    private final javafx.collections.ObservableList<RoutineSource> routineItems = FXCollections.observableArrayList();
    private final FilteredList<RoutineSource> filteredRoutines = new FilteredList<>(routineItems, r -> true);
    private final TextField routineFilter = new TextField();
    private final ListView<RoutineSource> routines = new ListView<>(filteredRoutines);

    private final TextField className = new TextField();
    private final TextField title = new TextField();
    private final TextField description = new TextField();
    private final ComboBox<FamilyDTO> family = new ComboBox<>();
    private final TextField inputType = new TextField();
    private final TextField outputType = new TextField();
    private final CheckBox resumable = new CheckBox();
    private final Label validationBanner = new Label();

    private final ComboBox<OperationDTO> operationPicker = new ComboBox<>();
    private final TextArea imports = new TextArea();
    private final TextArea sharedOperations = new TextArea();

    private final Label syntaxStatus = new Label();
    private final Label parameterHint = new Label();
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
    private final KeyBindings keyBindings;
    private RoutineSource baseline = EMPTY;
    private RoutineSource activeSource;
    private boolean changingSelection;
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

        // --- Sidebar: Routines list ---
        routineFilter.setPromptText("Filter routines…");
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

        var sidebarHeader = new Label("Routines");
        sidebarHeader.getStyleClass().add("routine-section-title");
        var listToolbar = new FlowPane(6, 4, create, refresh);
        var sidebar = new VBox(8, sidebarHeader, listToolbar, routineFilter, routines);
        sidebar.getStyleClass().add("routine-sidebar");
        sidebar.setMinWidth(180);
        VBox.setVgrow(routines, Priority.ALWAYS);

        // --- Identity & Contract card ---
        className.setPromptText("e.g. my.routines.SummarizeNotes");
        title.setPromptText("Short friendly name (used by @title)");
        description.setPromptText("What this Routine does");
        inputType.setPromptText("e.g. java.lang.String");
        outputType.setPromptText("e.g. java.lang.String");

        family.setCellFactory(view -> familyCell());
        family.setButtonCell(familyCell());
        family.setPromptText("Optional: pick a Family to lock Input/Output");
        family.setMaxWidth(Double.MAX_VALUE);
        family.setMinWidth(0);
        HBox.setHgrow(family, Priority.ALWAYS);
        family.valueProperty().addListener((o, previous, selected) -> {
            if (selected != null) {
                inputType.setText(selected.inputType());
                outputType.setText(selected.outputType());
            }
            updateContract();
            updateValidationBanner();
            body.recheck();
        });
        inputType.disableProperty().bind(family.valueProperty().isNotNull());
        outputType.disableProperty().bind(family.valueProperty().isNotNull());

        var clearFamily = new Button("Clear");
        clearFamily.setMinWidth(Region.USE_PREF_SIZE);
        clearFamily.setOnAction(event -> family.setValue(null));

        var identityGrid = new GridPane();
        identityGrid.setHgap(10);
        identityGrid.setVgap(6);
        var c0 = new ColumnConstraints();
        c0.setPercentWidth(50);
        c0.setHgrow(Priority.ALWAYS);
        var c1 = new ColumnConstraints();
        c1.setPercentWidth(50);
        c1.setHgrow(Priority.ALWAYS);
        identityGrid.getColumnConstraints().addAll(c0, c1);

        identityGrid.add(labeled("Class name *", "required", className), 0, 0);
        identityGrid.add(labeled("Title", "optional", title), 1, 0);
        identityGrid.add(labeled("Description", "optional", description), 0, 1, 2, 1);
        identityGrid.add(labeled("Family", "optional — or set Input & Output below", new HBox(6, family, clearFamily)), 0, 2, 2, 1);
        identityGrid.add(labeled("Input type *", "required if no Family", inputType), 0, 3);
        identityGrid.add(labeled("Output type *", "required if no Family", outputType), 1, 3);
        var resumableRow = new HBox(8,
            resumable,
            new Label("Resumable across Core restarts (optional — uses checkpoint(...))")
        );
        resumableRow.setAlignment(Pos.CENTER_LEFT);
        identityGrid.add(resumableRow, 0, 4, 2, 1);

        validationBanner.setWrapText(true);
        validationBanner.setMaxWidth(Double.MAX_VALUE);

        var identityContent = new VBox(8, identityGrid, validationBanner);
        identityContent.getStyleClass().add("routine-card");
        var identityPane = new TitledPane("1. Identity & Contract", identityContent);
        identityPane.setExpanded(true);

        // --- Imports & Shared Operations card ---
        imports.setPrefRowCount(2);
        imports.setMinHeight(48);
        imports.getStyleClass().add("routine-mono-area");
        imports.setPromptText("One class per line (auto-added when you pick an Operation or @title)");

        sharedOperations.setPrefRowCount(2);
        sharedOperations.setMinHeight(48);
        sharedOperations.getStyleClass().add("routine-mono-area");
        sharedOperations.setPromptText("Optional: '<Type> <fieldName>' per line");

        var extrasGrid = new GridPane();
        extrasGrid.setHgap(10);
        extrasGrid.setVgap(4);
        var e0 = new ColumnConstraints();
        e0.setPercentWidth(50);
        e0.setHgrow(Priority.ALWAYS);
        var e1 = new ColumnConstraints();
        e1.setPercentWidth(50);
        e1.setHgrow(Priority.ALWAYS);
        extrasGrid.getColumnConstraints().addAll(e0, e1);
        extrasGrid.add(labeled("Imports", "optional", imports), 0, 0);
        extrasGrid.add(labeled("Shared Operations", "optional", sharedOperations), 1, 0);

        var extrasPane = new TitledPane("2. Imports & Shared Operations (optional)", extrasGrid);
        extrasPane.setExpanded(false);

        var topCards = new VBox(6, identityPane, extrasPane);
        topCards.setPadding(new Insets(0, 0, 4, 0));
        var fieldsScroll = new ScrollPane(topCards);
        fieldsScroll.setFitToWidth(true);
        fieldsScroll.setMinHeight(0);
        fieldsScroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");

        // --- Body toolbar (templates + insert Operation call) ---
        operationPicker.setPromptText("Pick Operation to inspect or insert…");
        operationPicker.setMaxWidth(Double.MAX_VALUE);
        operationPicker.setPrefWidth(260);
        operationPicker.setCellFactory(view -> operationCell());
        operationPicker.setButtonCell(operationCell());
        HBox.setHgrow(operationPicker, Priority.ALWAYS);

        var insertCallBtn = new Button("Insert call");
        insertCallBtn.setMinWidth(Region.USE_PREF_SIZE);
        insertCallBtn.setTooltip(new Tooltip("Insert core.run(Op.class, new Input(...)).await() and add required imports"));
        insertCallBtn.setOnAction(event -> insertSelectedOperationCall());

        var addImportBtn = new Button("Add import");
        addImportBtn.setMinWidth(Region.USE_PREF_SIZE);
        addImportBtn.setOnAction(event -> addSelectedOperationImport());

        var docsBtn = new Button("Docs");
        docsBtn.setMinWidth(Region.USE_PREF_SIZE);
        docsBtn.setOnAction(event -> openDocumentation());

        var templateMenu = buildTemplateMenu();

        var editorToolbar = new HBox(8,
            templateMenu,
            operationPicker,
            insertCallBtn,
            addImportBtn,
            docsBtn
        );
        editorToolbar.setAlignment(Pos.CENTER_LEFT);

        // --- Body editor + hints + actions ---
        body.setMinHeight(0);
        var bodyScroll = new VirtualizedScrollPane<>(body);
        bodyScroll.setMinHeight(0);

        parameterHint.getStyleClass().add("routine-hint-bar");
        parameterHint.setWrapText(true);
        parameterHint.setMaxWidth(Double.MAX_VALUE);

        syntaxStatus.setWrapText(true);
        syntaxStatus.setMaxWidth(Double.MAX_VALUE);

        var save = new Button("Save draft");
        save.setMinWidth(Region.USE_PREF_SIZE);
        save.setOnAction(event -> save());

        var compile = new Button("Compile Routine");
        compile.getStyleClass().add("routine-primary-button");
        compile.setMinWidth(Region.USE_PREF_SIZE);
        compile.setOnAction(event -> compile());

        editState.setStyle("-fx-text-fill: #9a6700; -fx-font-weight: 600;");
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var actionsBar = new HBox(8, save, compile, editState, spacer);
        actionsBar.setAlignment(Pos.CENTER_LEFT);

        var bodyHeader = new Label("3. Java execute(...) body — line numbers are body-relative");
        bodyHeader.getStyleClass().add("routine-section-title");

        var bodyPane = new VBox(6, bodyHeader, editorToolbar, bodyScroll, parameterHint, syntaxStatus, actionsBar);
        bodyPane.getStyleClass().add("routine-card");
        bodyPane.setMinHeight(0);
        VBox.setVgrow(bodyScroll, Priority.ALWAYS);

        // --- Bottom tabs: Diagnostics + Callable reference ---
        diagnostics.setEditable(false);
        diagnostics.setWrapText(true);
        diagnostics.getStyleClass().add("routine-mono-area");
        diagnostics.setPromptText("Compiler output and helpful explanations will appear here.");

        contract.setEditable(false);
        contract.setWrapText(true);
        contract.getStyleClass().add("routine-mono-area");

        diagnosticsTab = new Tab("Diagnostics", diagnostics);
        contractTab = new Tab("Callable reference", contract);
        bottomTabs.getTabs().addAll(diagnosticsTab, contractTab);
        bottomTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        bottomTabs.setMinHeight(0);

        var editorSplit = new SplitPane(fieldsScroll, bodyPane, bottomTabs);
        editorSplit.setOrientation(Orientation.VERTICAL);
        editorSplit.setDividerPositions(0.34, 0.78);
        editorSplit.setMinWidth(0);

        var split = new SplitPane(sidebar, editorSplit);
        split.setDividerPositions(0.22);
        setPadding(new Insets(10));
        setCenter(split);

        // --- Listeners ---
        className.textProperty().addListener((o, a, b) -> { updateDirty(); updateValidationBanner(); body.recheck(); });
        title.textProperty().addListener((o, a, b) -> updateDirty());
        description.textProperty().addListener((o, a, b) -> updateDirty());
        family.valueProperty().addListener((o, a, b) -> updateDirty());
        inputType.textProperty().addListener((o, a, b) -> { updateDirty(); updateValidationBanner(); updateContract(); updateParameterHint(); body.recheck(); });
        outputType.textProperty().addListener((o, a, b) -> { updateDirty(); updateValidationBanner(); updateContract(); updateParameterHint(); body.recheck(); });
        resumable.selectedProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); body.recheck(); });
        operationPicker.valueProperty().addListener((o, a, b) -> updateContract());
        imports.textProperty().addListener((o, a, b) -> updateDirty());
        sharedOperations.textProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); });
        body.textProperty().addListener((o, a, b) -> updateDirty());

        updateDirty();
        updateValidationBanner();
        updateContract();
        updateParameterHint();
    }

    private static VBox labeled(String titleText, String hintText, javafx.scene.Node control) {
        var main = new Label(titleText);
        main.getStyleClass().add("routine-field-label");
        var sub = new Label("  " + hintText);
        sub.getStyleClass().add("routine-field-optional");
        var header = new HBox(main, sub);
        header.setAlignment(Pos.BASELINE_LEFT);
        var box = new VBox(2, header, control);
        box.setMinWidth(0);
        return box;
    }

    private MenuButton buildTemplateMenu() {
        var menu = new MenuButton("Insert template");
        menu.setMinWidth(Region.USE_PREF_SIZE);

        menu.getItems().addAll(
            templateItem("Basic pass-through (return input)", () ->
                "return input;\n"),
            templateItem("Run an Operation and await result", () -> {
                var selected = operationPicker.getValue();
                if (selected != null) {
                    return operationCallSnippet(selected) + "\nreturn result;\n";
                }
                return "var opInput = /* create input */;\nvar result = core.run(MyOperation.class, opInput).await();\nreturn result;\n";
            }),
            templateItem("Emit intermediate output", () ->
                "output.accept(/* intermediate value */);\nreturn /* final value */;\n"),
            templateItem("Ask owner & notify", () ->
                "core.notifyOwner(\"Starting work...\");\nString answer = core.askOwner(\"How should I proceed?\");\nreturn /* result using answer */;\n"),
            templateItem("Resumable checkpoint example", () -> {
                resumable.setSelected(true);
                return "var step1 = /* first step */;\ncheckpoint(step1);\nreturn /* final step using step1 */;\n";
            })
        );
        return menu;
    }

    private MenuItem templateItem(String label, java.util.function.Supplier<String> snippet) {
        var item = new MenuItem(label);
        item.setOnAction(e -> {
            String text = snippet.get();
            body.replaceSelection(text);
            body.requestFocus();
        });
        return item;
    }

    private String operationCallSnippet(OperationDTO op) {
        String opDisplay = ClassNames.display(op.className());
        if (op.inputType() == null || op.inputType().name().equals("java.lang.Void")) {
            return "var result = core.run(" + opDisplay + ".class, null).await();";
        }
        String inputExpr = constructorSkeleton(op.inputType(), true);
        return "var result = core.run(\n    " + opDisplay + ".class,\n    "
            + inputExpr.replace("\n", "\n    ") + "\n).await();";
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
            diagnostics.setText("Pick an Operation from the dropdown above first to insert its call snippet.");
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

    private void updateValidationBanner() {
        String error = headerValidationError();
        validationBanner.getStyleClass().removeAll("routine-validation-error", "routine-validation-ok");
        if (!error.isEmpty()) {
            validationBanner.setText("Required before compiling: " + error);
            validationBanner.getStyleClass().add("routine-validation-error");
        } else {
            validationBanner.setText("Header complete — ready to compile when the body is valid.");
            validationBanner.getStyleClass().add("routine-validation-ok");
        }
    }

    private String headerValidationError() {
        if (className.getText().isBlank()) {
            return "Enter a Class name.";
        }
        if (family.getValue() == null
            && (inputType.getText().isBlank() || outputType.getText().isBlank())) {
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
        int line = 1;
        for (int i = 0; i < caret; i++) {
            if (text.charAt(i) == '\n') line++;
        }
        String before = text.substring(0, caret);

        var newMatcher = Pattern.compile(
            "\\bnew\\s+([A-Za-z_][A-Za-z0-9_.]*)\\s*\\([^);]*$"
        ).matcher(before);
        if (newMatcher.find()) {
            String ctorType = newMatcher.group(1);
            for (TypeDTO type : knownTypes()) {
                if (sameType(type.name(), ctorType) && type.fields() != null && !type.fields().isEmpty()) {
                    parameterHint.setText("Line " + line + " · " + ClassNames.display(type.name())
                        + "(" + formatFields(type) + ")");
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
                    String inDesc = op.inputType() == null ? "?" : ClassNames.display(op.inputType().name())
                        + (op.inputType().fields() != null && !op.inputType().fields().isEmpty()
                            ? "(" + formatFields(op.inputType()) + ")" : "");
                    String outDesc = op.outputType() == null ? "?" : ClassNames.display(op.outputType().name());
                    parameterHint.setText("Line " + line + " · core.run(" + ClassNames.display(op.className())
                        + ".class, input: " + inDesc + ") → " + outDesc);
                    return;
                }
            }
        }

        String inTxt = inputType.getText().isBlank() ? "?" : ClassNames.display(inputType.getText().strip());
        String outTxt = outputType.getText().isBlank() ? "?" : ClassNames.display(outputType.getText().strip());
        parameterHint.setText("Line " + line + " · execute(" + inTxt + " input) → " + outTxt
            + " · Tip: type @title to insert an Operation, or Ctrl+Space for snippets");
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
        String input = selectedFamily == null ? inputType.getText().strip() : selectedFamily.inputType();
        String output = selectedFamily == null ? outputType.getText().strip() : selectedFamily.outputType();

        lines.append("Execute signature:\n  ")
            .append(output.isBlank() ? "<Output>" : ClassNames.display(output)).append(" execute(")
            .append(input.isBlank() ? "<Input>" : ClassNames.display(input)).append(" input, Consumer<")
            .append(output.isBlank() ? "<Output>" : ClassNames.display(output)).append("> output)\n\n")
            .append("Available helpers:\n")
            .append("  core.run(Op.class, input).await()  -> run Operation and wait for output\n")
            .append("  output.accept(value)               -> emit intermediate output\n")
            .append("  core.askOwner(message)             -> String (waits for owner reply)\n")
            .append("  core.notifyOwner(message)          -> send notification\n");
        if (resumable.isSelected()) {
            lines.append("  checkpoint(values...)              -> top-level continuation point\n");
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
                .append("  Example: ").append(operationCallSnippet(operation)).append("\n");
            appendType(lines, "Input", operation.inputType(), "  ");
            appendType(lines, "Output", operation.outputType(), "  ");
        } else if (selectedFamily == null) {
            lines.append("\nPick a Family or Operation to inspect its contract and copyable call example.");
        }
        for (String declaration : readLines(sharedOperations)) {
            String[] parts = declaration.strip().split("\\s+");
            if (parts.length != 2) continue;
            for (var shared : operationPicker.getItems()) {
                if (!sameType(shared.className(), parts[0])) continue;
                lines.append("\nShared Operation: ").append(parts[1])
                    .append(" (").append(shared.className()).append(")\n");
                appendType(lines, "Input", shared.inputType(), "  ");
                appendType(lines, "Output", shared.outputType(), "  ");
            }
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
            if ("input".equals(receiver)) addFields(result, inputType.getText());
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
            for (var operation : operationPicker.getItems()) {
                addTypeSuggestion(result, operation.className());
            }
            for (var item : family.getItems()) {
                addTypeSuggestion(result, item.className());
            }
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
            if (!trimmed.isEmpty()) {
                lines.add(trimmed);
            }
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
            inputType.getText().strip(),
            outputType.getText().strip(),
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
        inputType.setText(selected == null ? source.inputType() : selected.inputType());
        outputType.setText(selected == null ? source.outputType() : selected.outputType());
        resumable.setSelected(source.resumable());
        imports.setText(source.imports() == null ? "" : String.join("\n", source.imports()));
        sharedOperations.setText(source.sharedOperations() == null ? "" : String.join("\n", source.sharedOperations()));
        body.replaceText(source.body() == null ? "" : source.body());
        updateContract();
        updateValidationBanner();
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
        editState.setText(isDirty() ? "● Unsaved changes" : "");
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
            diagnostics.setText("Cannot save: enter a Class name first.");
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            className.requestFocus();
            return;
        }
        request(client -> {
            client.saveRoutine(source);
            return source;
        }, saved -> {
            showSaved(saved);
            diagnostics.setText("Draft saved.");
            if (afterSave != null) afterSave.run();
        });
    }

    private void compile() {
        var source = readForm();
        String validation = headerValidationError();
        if (!validation.isEmpty()) {
            diagnostics.setText("Cannot compile yet: " + validation + "\n\nFix the highlighted fields in section 1 (Identity & Contract) and try again.");
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            if (source.className().isBlank()) {
                className.requestFocus();
            } else if (source.inputType().isBlank()) {
                inputType.requestFocus();
            } else if (source.outputType().isBlank()) {
                outputType.requestFocus();
            }
            return;
        }

        request(client -> client.compileRoutine(source), result -> {
            showSaved(source);
            String messages = String.join("\n\n", result.diagnostics());
            String status = result.successful()
                ? "Compiled successfully. It will be available at the next Core start."
                : "Compilation failed (your draft was saved).";
            var matcher = Pattern.compile("(?m)^Body line (\\d+), column (\\d+):").matcher(messages);
            boolean hasBodyLine = matcher.find();
            String note = !result.successful() && !messages.isEmpty() && !hasBodyLine
                ? "\n\nNote: line numbers in the compiler output below refer to the generated Java class, not the body editor."
                : "";
            diagnostics.setText(status + note + (messages.isEmpty() ? "" : "\n\n" + messages));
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
