package escoria.dashboard;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

import escoria.protocol.FamilyDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.RoutineSource;
import escoria.protocol.TypeDTO;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

public class RoutineEditor extends BorderPane {

    private record LoadedData(
        List<FamilyDTO> families,
        List<OperationDTO> operations,
        List<RoutineSource> routines
    ) {}

    private final ListView<RoutineSource> routines = new ListView<>();

    private final TextField className = new TextField();
    private final ComboBox<FamilyDTO> family = new ComboBox<>();
    private final TextField inputType = new TextField();
    private final TextField outputType = new TextField();
    private final CheckBox resumable = new CheckBox();
    private final ComboBox<OperationDTO> operationPicker = new ComboBox<>();
    private final TextArea imports = new TextArea();
    private final TextArea body = new TextArea();
    private final TextArea diagnostics = new TextArea();
    private static final RoutineSource EMPTY = new RoutineSource(
        "", null, "", "", false, List.of(), ""
    );

    private final Label editState = new Label();
    private RoutineSource baseline = EMPTY;
    private RoutineSource activeSource;
    private boolean changingSelection;
    private boolean requestInFlight;
    private boolean loaded;

    public RoutineEditor() {

        routines.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(RoutineSource source, boolean empty) {
                super.updateItem(source, empty);
                setText(empty || source == null ? null : ClassNames.display(source.className()));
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
        clearFamily.setOnAction(event -> family.setValue(null));

        operationPicker.setPromptText("Select Operation to import");
        operationPicker.setMaxWidth(Double.MAX_VALUE);
        operationPicker.setCellFactory(view -> operationCell());
        operationPicker.setButtonCell(operationCell());
        HBox.setHgrow(operationPicker, Priority.ALWAYS);

        var addOperation = new Button("Add import");
        addOperation.setOnAction(event -> addSelectedOperationImport());

        var clearOperation = new Button("Clear");
        clearOperation.setOnAction(event -> operationPicker.setValue(null));

        var openOperationDocs = new Button("Docs");
        openOperationDocs.setOnAction(event -> openDocumentation());

        imports.setPrefRowCount(3);
        imports.setPromptText("One fully qualified Java class per line");

        diagnostics.setEditable(false);
        diagnostics.setPrefRowCount(6);

        var fields = new GridPane();
        fields.setHgap(8);
        fields.setVgap(8);
        fields.addRow(0, new Label("Class name"), className);
        fields.addRow(1, new Label("Family"),
            new HBox(8, family, clearFamily));
        fields.addRow(2, new Label("Input type"), inputType);
        fields.addRow(3, new Label("Output type"), outputType);
        fields.addRow(4, new Label("Resumable"), resumable);
        fields.addRow(5, new Label("Imports"),
            new VBox(6,
                new HBox(8, operationPicker, addOperation, clearOperation, openOperationDocs),
                imports
            ));
        GridPane.setHgrow(className, Priority.ALWAYS);
        GridPane.setHgrow(inputType, Priority.ALWAYS);
        GridPane.setHgrow(outputType, Priority.ALWAYS);

        var create = new Button("New");
        create.setOnAction(event -> beforeLeaving(() -> presentSource(null)));

        var refresh = new Button("Refresh");
        refresh.setOnAction(event -> refresh());

        var save = new Button("Save");
        save.setOnAction(event -> save());

        var compile = new Button("Compile");
        compile.setOnAction(event -> compile());

        var list = new VBox(8, new HBox(8, create, refresh), routines);
        VBox.setVgrow(routines, Priority.ALWAYS);

        var editor = new VBox(8,
            fields, new Label("Java body"), body,
            new HBox(8, save, compile, editState),
            new Label("Compiler diagnostics"), diagnostics
        );
        VBox.setVgrow(body, Priority.ALWAYS);

        var split = new SplitPane(list, editor);
        split.setDividerPositions(0.25);
        setPadding(new Insets(8));
        setCenter(split);

        className.textProperty().addListener((observable, oldValue, value) -> updateDirty());
        family.valueProperty().addListener((observable, oldValue, value) -> updateDirty());
        inputType.textProperty().addListener((observable, oldValue, value) -> updateDirty());
        outputType.textProperty().addListener((observable, oldValue, value) -> updateDirty());
        resumable.selectedProperty().addListener((observable, oldValue, value) -> updateDirty());
        imports.textProperty().addListener((observable, oldValue, value) -> updateDirty());
        body.textProperty().addListener((observable, oldValue, value) -> updateDirty());
        updateDirty();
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
        var lines = new ArrayList<String>();
        for (String line : imports.getText().lines().toList()) {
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
            selected == null ? null : selected.className(),
            inputType.getText().strip(),
            outputType.getText().strip(),
            resumable.isSelected(),
            readImports(),
            body.getText()
        );
    }

    private void showSource(RoutineSource source) {
        className.setText(source.className());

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
        body.setText(source.body());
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
        if (source.className().isBlank()) {
            diagnostics.setText("Enter a class name.");
            return;
        }

        request(client -> client.compileRoutine(source), result -> {
            // The Core saves the source before attempting compilation.
            showSaved(source);
            String messages = String.join("\n\n", result.diagnostics());
            String status = result.successful()
                ? "Compiled. Available at the next Core start."
                : "Compilation failed. Source saved.";
            diagnostics.setText(status + (messages.isEmpty() ? "" : "\n\n" + messages));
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
