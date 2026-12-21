package escoria.dashboard;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

import escoria.protocol.FamilyDTO;
import escoria.protocol.FieldDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.RoutineSource;
import escoria.protocol.TypeDTO;
import org.fxmisc.flowless.VirtualizedScrollPane;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

public class RoutineEditor extends BorderPane {

    private record LoadedData(
        List<FamilyDTO> families,
        List<OperationDTO> operations,
        List<RoutineSource> routines
    ) {}

    private final ListView<RoutineSource> routines = new ListView<>();

    private final TextField className = new TextField();
    private final TextField title = new TextField();
    private final TextField description = new TextField();
    private final ComboBox<FamilyDTO> family = new ComboBox<>();
    private final TextField inputType = new TextField();
    private final TextField outputType = new TextField();
    private final CheckBox resumable = new CheckBox();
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
    private final KeyBindings keyBindings;
    private final TextArea contract = new TextArea();
    private final TextArea diagnostics = new TextArea();
    private final TabPane bottomTabs = new TabPane();
    private final Tab diagnosticsTab;
    private final Tab contractTab;
    private static final RoutineSource EMPTY = new RoutineSource(
        "", "", "", null, "", "", false, List.of(), List.of(), ""
    );

    private final Label editState = new Label();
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
        applyShortcuts();
        this.keyBindings.addListener(this::applyShortcuts);
        body.setHeaderValidation(this::headerValidationError);
        body.setKnownClassNames(this::knownOperationClassNames);
        body.setCaretHintUpdater(this::updateParameterHint);

        routines.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(RoutineSource source, boolean empty) {
                super.updateItem(source, empty);
                String label = empty || source == null ? null
                    : (source.title() != null && !source.title().isBlank()
                        ? source.title()
                        : ClassNames.display(source.className()));
                setText(label);
                setTooltip(empty || source == null ? null
                    : new Tooltip(source.className()));
            }
        });
        routines.getSelectionModel().selectedItemProperty().addListener(
            (observable, previous, source) -> {
                if (changingSelection || source == activeSource) {
                    return;
                }
                // A ListView changes its selection before notifying us. Restore the
                // current Routine until the owner resolves any unsaved changes.
                restoreSelection();
                if (source != null) {
                    beforeLeaving(() -> presentSource(source));
                }
            }
        );

        family.setCellFactory(view -> familyCell());
        family.setButtonCell(familyCell());

        family.valueProperty().addListener(
            (observable, previous, selected) -> {
                if (selected != null) {
                    inputType.setText(selected.inputType());
                    outputType.setText(selected.outputType());
                }
            }
        );

        inputType.disableProperty().bind(
            family.valueProperty().isNotNull()
        );

        outputType.disableProperty().bind(
            family.valueProperty().isNotNull()
        );

        var clearFamily = new Button("Clear");
        clearFamily.setMinWidth(Region.USE_PREF_SIZE);
        clearFamily.setOnAction(event -> family.setValue(null));

        family.setMaxWidth(Double.MAX_VALUE);
        family.setMinWidth(0);
        HBox.setHgrow(family, Priority.ALWAYS);

        operationPicker.setPromptText("Select Operation to import");
        operationPicker.setMaxWidth(Double.MAX_VALUE);
        operationPicker.setMinWidth(0);
        operationPicker.setCellFactory(view -> operationCell());
        operationPicker.setButtonCell(operationCell());
        HBox.setHgrow(operationPicker, Priority.ALWAYS);

        var addOperation = new Button("Add import");
        addOperation.setMinWidth(Region.USE_PREF_SIZE);
        addOperation.setOnAction(event -> addSelectedOperationImport());

        var clearOperation = new Button("Clear");
        clearOperation.setMinWidth(Region.USE_PREF_SIZE);
        clearOperation.setOnAction(event -> operationPicker.setValue(null));

        var openOperationDocs = new Button("Docs");
        openOperationDocs.setMinWidth(Region.USE_PREF_SIZE);
        openOperationDocs.setOnAction(event -> openDocumentation());

        contract.setEditable(false);
        contract.setMinHeight(0);
        family.valueProperty().addListener((o, previous, selected) -> { updateContract(); body.recheck(); });
        operationPicker.valueProperty().addListener((o, previous, selected) -> updateContract());
        inputType.textProperty().addListener((o, previous, value) -> { updateContract(); body.recheck(); });
        outputType.textProperty().addListener((o, previous, value) -> { updateContract(); body.recheck(); });
        resumable.selectedProperty().addListener((o, previous, value) -> { updateContract(); body.recheck(); });
        sharedOperations.textProperty().addListener((o, previous, value) -> updateContract());

        imports.setPrefRowCount(2);
        imports.setMinHeight(Region.USE_PREF_SIZE);
        imports.setPromptText("One fully qualified Java class per line");

        sharedOperations.setPrefRowCount(2);
        sharedOperations.setMinHeight(Region.USE_PREF_SIZE);
        sharedOperations.setPromptText("Optional shared Operations, one '<Type> <name>' per line (e.g. OnnxTextEncode encoder)");

        body.setMinHeight(0);
        var bodyScroll = new VirtualizedScrollPane<>(body);
        bodyScroll.setMinHeight(0);
        parameterHint.setWrapText(true);
        parameterHint.setStyle("-fx-text-fill: #335c81; -fx-font-size: 11px;");
        syntaxStatus.setWrapText(true);

        diagnostics.setEditable(false);
        diagnostics.setMinHeight(0);

        var labelColumn = new ColumnConstraints();
        labelColumn.setMinWidth(Region.USE_PREF_SIZE);
        var valueColumn = new ColumnConstraints();
        valueColumn.setHgrow(Priority.ALWAYS);
        valueColumn.setMinWidth(0);

        var operationActions = new FlowPane(6, 4, addOperation, clearOperation, openOperationDocs);

        var fields = new GridPane();
        fields.getColumnConstraints().addAll(labelColumn, valueColumn);
        fields.setHgap(8);
        fields.setVgap(6);
        fields.setPadding(new Insets(4));
        title.setPromptText("Short human-friendly title");
        description.setPromptText("Brief explanation of what this Routine does");

        fields.addRow(0, new Label("Class name *"), className);
        fields.addRow(1, new Label("Title (optional)"), title);
        fields.addRow(2, new Label("Description (optional)"), description);
        fields.addRow(3, new Label("Family * (or I/O)"),
            new HBox(8, family, clearFamily));
        fields.addRow(4, new Label("Input type *"), inputType);
        fields.addRow(5, new Label("Output type *"), outputType);
        fields.addRow(6, new Label("Resumable (optional)"), resumable);
        fields.addRow(7, new Label("Imports (optional)"),
            new VBox(6,
                operationPicker,
                operationActions,
                imports
            ));
        fields.addRow(8, new Label("Shared Operations (optional)"), sharedOperations);

        var fieldsScroll = new ScrollPane(fields);
        fieldsScroll.setFitToWidth(true);
        fieldsScroll.setMinHeight(0);

        var create = new Button("New");
        create.setMinWidth(Region.USE_PREF_SIZE);
        create.setOnAction(event -> beforeLeaving(() -> presentSource(null)));

        var refresh = new Button("Refresh");
        refresh.setMinWidth(Region.USE_PREF_SIZE);
        refresh.setOnAction(event -> refresh());

        var save = new Button("Save");
        save.setMinWidth(Region.USE_PREF_SIZE);
        save.setOnAction(event -> save());

        var compile = new Button("Compile");
        compile.setMinWidth(Region.USE_PREF_SIZE);
        compile.setOnAction(event -> compile());

        editState.setWrapText(true);

        var listToolbar = new FlowPane(6, 4, create, refresh);
        var list = new VBox(8, listToolbar, routines);
        list.setMinWidth(0);
        VBox.setVgrow(routines, Priority.ALWAYS);

        var actionsBar = new FlowPane(8, 4, save, compile, editState);
        var bodyPane = new VBox(4, new Label("Java body (line numbers are body-relative)"), bodyScroll, parameterHint, syntaxStatus, actionsBar);
        bodyPane.setMinHeight(0);
        bodyPane.setPadding(new Insets(4));
        VBox.setVgrow(bodyScroll, Priority.ALWAYS);

        diagnosticsTab = new Tab("Diagnostics", diagnostics);
        contractTab = new Tab("Callable reference", contract);
        bottomTabs.getTabs().addAll(diagnosticsTab, contractTab);
        bottomTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        bottomTabs.setMinHeight(0);

        var editorSplit = new SplitPane(fieldsScroll, bodyPane, bottomTabs);
        editorSplit.setOrientation(Orientation.VERTICAL);
        editorSplit.setDividerPositions(0.42, 0.76);
        editorSplit.setMinWidth(0);

        var split = new SplitPane(list, editorSplit);
        split.setDividerPositions(0.25);
        setPadding(new Insets(8));
        setCenter(split);

        className.textProperty().addListener((observable, oldValue, value) -> { updateDirty(); body.recheck(); });
        title.textProperty().addListener((observable, oldValue, value) -> updateDirty());
        description.textProperty().addListener((observable, oldValue, value) -> updateDirty());
        family.valueProperty().addListener((observable, oldValue, value) -> updateDirty());
        inputType.textProperty().addListener((observable, oldValue, value) -> updateDirty());
        outputType.textProperty().addListener((observable, oldValue, value) -> updateDirty());
        resumable.selectedProperty().addListener((observable, oldValue, value) -> updateDirty());
        imports.textProperty().addListener((observable, oldValue, value) -> updateDirty());
        sharedOperations.textProperty().addListener((observable, oldValue, value) -> updateDirty());
        body.textProperty().addListener((observable, oldValue, value) -> updateDirty());
        updateDirty();
        updateContract();
        updateParameterHint();
    }

    private void applyShortcuts() {
        body.setShortcuts(
            keyBindings.get(KeyBindings.INSERT_BY_TITLE),
            keyBindings.get(KeyBindings.SUGGESTIONS)
        );
        body.recheck();
    }

    private String headerValidationError() {
        if (className.getText().isBlank()) {
            return "Class name is required.";
        }
        if (family.getValue() == null
            && (inputType.getText().isBlank() || outputType.getText().isBlank())) {
            return "Select a Family or enter both Input type and Output type.";
        }
        return "";
    }

    private java.util.Set<String> knownOperationClassNames() {
        var names = new java.util.HashSet<String>();
        for (var operation : operationPicker.getItems()) {
            String display = ClassNames.display(operation.className());
            names.add(display);
            names.add(operation.className().replace('$', '.'));
        }
        for (var routine : routines.getItems()) {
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

        var newMatcher = java.util.regex.Pattern.compile(
            "\\bnew\\s+([A-Za-z_][A-Za-z0-9_.]*)\\s*\\([^);]*$"
        ).matcher(before);
        if (newMatcher.find()) {
            String ctorType = newMatcher.group(1);
            for (TypeDTO type : knownTypes()) {
                if (sameType(type.name(), ctorType) && type.fields() != null && !type.fields().isEmpty()) {
                    parameterHint.setText("Body line " + line + " · " + ClassNames.display(type.name())
                        + "(" + formatFields(type) + ")");
                    return;
                }
            }
        }

        var runMatcher = java.util.regex.Pattern.compile(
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
                    parameterHint.setText("Body line " + line + " · core.run(" + ClassNames.display(op.className())
                        + ".class, input: " + inDesc + ") -> " + outDesc);
                    return;
                }
            }
        }

        parameterHint.setText("Body line " + line + " · " + ClassNames.display(inputType.getText().strip())
            + " input -> " + ClassNames.display(outputType.getText().strip()));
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
            protected void updateItem(
                FamilyDTO item, boolean empty
            ) {
                super.updateItem(item, empty);

                setText(empty || item == null
                    ? null
                    : ClassNames.display(item.className()));
                setTooltip(empty || item == null ? null
                    : new Tooltip(item.className()));
            }
        };
    }

    private ListCell<OperationDTO> operationCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(
                OperationDTO item, boolean empty
            ) {
                super.updateItem(item, empty);

                setText(empty || item == null
                    ? null
                    : ClassNames.display(item.className()));
                setTooltip(empty || item == null ? null
                    : new Tooltip(item.className()));
            }
        };
    }

    /** Display-only reference; Routine source and callable identity remain unchanged. */
    private void updateContract() {
        var lines = new StringBuilder();
        var selectedFamily = family.getValue();
        String input = selectedFamily == null ? inputType.getText().strip() : selectedFamily.inputType();
        String output = selectedFamily == null ? outputType.getText().strip() : selectedFamily.outputType();

        lines.append("Your execute signature:\n")
            .append(ClassNames.display(output)).append(" execute(")
            .append(ClassNames.display(input)).append(" input, Consumer<")
            .append(ClassNames.display(output)).append("> output");
        if (resumable.isSelected()) {
            lines.append(", int position, Object[] values, ")
                .append("BiConsumer<Integer, Object[]> recordCheckpoint");
        }
        lines.append(")\n\n")
            .append("core.run(operation, input) -> Run\n")
            .append("Run.await() -> final output\n")
            .append("output.accept(value) -> intermediate output\n")
            .append("core.askOwner(message) -> String (waits for owner)\n")
            .append("core.notifyOwner(message) -> void\n");
        if (resumable.isSelected()) {
            lines.append("checkpoint(values...) -> continuation point (top-level body statement)\n");
        }

        if (selectedFamily != null) {
            lines.append("\nFamily: ").append(ClassNames.display(selectedFamily.className()))
                .append(" (").append(selectedFamily.className()).append(")\n");
            appendKnownType(lines, "Input", selectedFamily.inputType());
            appendKnownType(lines, "Output", selectedFamily.outputType());
        }

        var operation = operationPicker.getValue();
        if (operation != null) {
            lines.append("\nOperation: ").append(ClassNames.display(operation.className()))
                .append(" (").append(operation.className()).append(")\n");
            lines.append("Families: ");
            lines.append(operation.families() == null || operation.families().isEmpty()
                ? "none"
                : String.join(", ", operation.families().stream()
                    .map(ClassNames::display).toList()));
            lines.append('\n');
            appendType(lines, "Input", operation.inputType(), "  ");
            appendType(lines, "Output", operation.outputType(), "  ");
        } else if (selectedFamily == null) {
            lines.append("\nSelect a family or Operation to inspect its contract.");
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
        if (type == null) {
            return;
        }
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
        if (operation == null) {
            return;
        }

        var updated = new LinkedHashSet<>(readImports());
        String opImport = operation.className().replace('$', '.');
        if (opImport.contains(".")) {
            updated.add(opImport);
        }
        addImportableType(updated, operation.inputType());
        addImportableType(updated, operation.outputType());
        imports.setText(String.join("\n", updated));
    }

    private static void addImportableType(
        LinkedHashSet<String> target, TypeDTO type
    ) {
        if (type == null) {
            return;
        }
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
        var entries = new java.util.LinkedHashMap<String, RoutineCodeArea.TitleEntry>();
        for (var operation : operationPicker.getItems()) {
            addTitleEntry(entries, operation.title(), operation.className());
        }
        for (var routine : routines.getItems()) {
            addTitleEntry(entries, routine.title(), routine.className());
        }
        return List.copyOf(entries.values());
    }

    private static void addTitleEntry(
        java.util.Map<String, RoutineCodeArea.TitleEntry> target,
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
            for (String value : List.of("run(", "askOwner(", "notifyOwner("))
                result.add(new RoutineCodeArea.Suggestion(value, null));
        } else if (context.endsWith("output.")) {
            result.add(new RoutineCodeArea.Suggestion("accept(", null));
        } else if (context.endsWith(".")) {
            String receiver = memberReceiver(context);
            if ("input".equals(receiver)) addFields(result, inputType.getText());
            if (isRunReceiver(context, receiver))
                result.add(new RoutineCodeArea.Suggestion("await()", null));
            if (!receiver.isEmpty()) {
                for (TypeDTO type : knownTypes()) {
                    if (hasDeclaredType(before, receiver, type.name()))
                        addFields(result, type.name());
                }
                addNestedTypes(result, receiver);
            }
            addEnumSuggestions(result, context);
        } else {
            for (var operation : operationPicker.getItems()) addTypeSuggestion(result, operation.className());
            for (var item : family.getItems()) addTypeSuggestion(result, item.className());
            for (TypeDTO type : knownTypes()) addTypeSuggestion(result, type.name());
            for (String value : List.of("core", "input", "output"))
                result.add(new RoutineCodeArea.Suggestion(value, null));
            if (resumable.isSelected()) result.add(new RoutineCodeArea.Suggestion("checkpoint(", null));
            for (String declaration : readLines(sharedOperations)) {
                var parts = declaration.strip().split("\\s+");
                if (parts.length > 1)
                    result.add(new RoutineCodeArea.Suggestion(parts[parts.length - 1], null));
            }
        }
        return result;
    }

    private List<TypeDTO> knownTypes() {
        var types = new java.util.LinkedHashMap<String, TypeDTO>();
        for (var operation : operationPicker.getItems()) {
            collectTypes(types, operation.inputType());
            collectTypes(types, operation.outputType());
        }
        return List.copyOf(types.values());
    }

    private static void collectTypes(java.util.Map<String, TypeDTO> types, TypeDTO type) {
        if (type == null || type.name() == null || types.containsKey(type.name())) return;
        types.put(type.name(), type);
        if (type.fields() != null)
            for (var field : type.fields()) collectTypes(types, field.type());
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
        String types = "(?:" + java.util.regex.Pattern.quote(canonical) + "|" +
            java.util.regex.Pattern.quote(simple) + "|" +
            java.util.regex.Pattern.quote(ClassNames.display(canonical)) + ")";
        String variableName = java.util.regex.Pattern.quote(variable);
        return java.util.regex.Pattern.compile("(?<![\\w.$])" + types + "\\s+" + variableName + "\\b").matcher(source).find()
            || java.util.regex.Pattern.compile("\\bvar\\s+" + variableName + "\\s*=\\s*new\\s+" + types + "\\s*\\(").matcher(source).find();
    }

    private static boolean isRunReceiver(String source, String receiver) {
        if (source.matches("(?s).*\\bcore\\s*\\.\\s*run\\s*\\([^;]*\\)\\s*\\.$")) return true;
        if (receiver.isEmpty()) return false;
        if (hasDeclaredType(source, receiver, "escoria.core.Run")) return true;
        String variable = java.util.regex.Pattern.quote(receiver);
        return java.util.regex.Pattern.compile("\\bvar\\s+" + variable +
            "\\s*=\\s*core\\s*\\.\\s*run\\s*\\(").matcher(source).find();
    }

    private void addFields(List<RoutineCodeArea.Suggestion> result, String name) {
        for (TypeDTO type : knownTypes()) {
            if (sameType(type.name(), name) && type.fields() != null)
                for (var field : type.fields())
                    result.add(new RoutineCodeArea.Suggestion(field.name() + "()", null));
        }
    }

    private void addNestedTypes(List<RoutineCodeArea.Suggestion> result, String receiver) {
        for (TypeDTO type : knownTypes()) {
            if (type.name() == null) continue;
            String display = ClassNames.display(type.name());
            int lastDot = display.lastIndexOf('.');
            if (lastDot > 0) {
                String parent = display.substring(0, lastDot);
                if (parent.equals(receiver) || parent.endsWith("." + receiver))
                    result.add(new RoutineCodeArea.Suggestion(display.substring(lastDot + 1), null));
            }
        }
    }

    private void addEnumSuggestions(List<RoutineCodeArea.Suggestion> result, String context) {
        String name = memberReceiver(context);
        for (TypeDTO type : knownTypes()) {
            if (sameType(type.name(), name) && type.enumValues() != null)
                for (String value : type.enumValues())
                    result.add(new RoutineCodeArea.Suggestion(value, null));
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

        inputType.setText(selected == null
            ? source.inputType() : selected.inputType());
        outputType.setText(selected == null
            ? source.outputType() : selected.outputType());
        resumable.setSelected(source.resumable());
        imports.setText(source.imports() == null
            ? "" : String.join("\n", source.imports()));
        sharedOperations.setText(source.sharedOperations() == null
            ? "" : String.join("\n", source.sharedOperations()));
        body.replaceText(source.body() == null ? "" : source.body());
        updateContract();
    }

    /** A close with unsaved edits is deferred until Save or Discard; Cancel keeps the window. */
    public boolean mayClose(Runnable closeAfterResolution) {
        if (!isDirty()) {
            return true;
        }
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
        editState.setText(isDirty() ? "Unsaved changes" : "");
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
                routines.getSelectionModel().clearSelection();
                routines.getItems().setAll(data.routines());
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
            diagnostics.setText("Enter a class name.");
            return;
        }

        request(client -> {
            client.saveRoutine(source);
            return source;
        }, saved -> {
            showSaved(saved);
            diagnostics.setText("Saved.");
            if (afterSave != null) {
                afterSave.run();
            }
        });
    }

    private void compile() {
        var source = readForm();
        String validation = headerValidationError();
        if (!validation.isEmpty()) {
            diagnostics.setText("Cannot compile: " + validation);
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
            // The Core saves the source before attempting compilation.
            showSaved(source);
            String messages = String.join("\n\n", result.diagnostics());
            String status = result.successful()
                ? "Compiled. Available at the next Core start."
                : "Compilation failed. Source saved.";
            var matcher = java.util.regex.Pattern.compile(
                "(?m)^Body line (\\d+), column (\\d+):"
            ).matcher(messages);
            boolean hasBodyLine = matcher.find();
            String note = !result.successful() && !messages.isEmpty() && !hasBodyLine
                ? "\n\n(Line numbers below refer to the generated Java class, not the body editor.)"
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
                    body.moveTo(Math.min(offset + Math.max(0, column - 1),
                        offset + lines[line - 1].length()));
                    body.requestFollowCaret();
                    body.requestFocus();
                }
            }
        });
    }

    private void showSaved(RoutineSource source) {
        changingSelection = true;
        try {
            routines.getSelectionModel().clearSelection();
            routines.getItems().removeIf(item -> item.className().equals(source.className()));
            routines.getItems().add(source);
            routines.getItems().sort(Comparator.comparing(RoutineSource::className));
        } finally {
            changingSelection = false;
        }
        presentSource(source);
    }

    private <T> void request(
        CoreRequest.Request<T> action,
        Consumer<T> onSuccess
    ) {
        var task = CoreRequest.create(action);

        // One editor action at a time; JavaFX event handlers own all UI state.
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
            diagnostics.setText(task.getException().toString());
        });

        var thread = new Thread(task, "Routine editor request");
        thread.setDaemon(true);
        thread.start();
    }
}
