package escoria.dashboard;

import java.util.Comparator;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import escoria.protocol.CoreClient;
import escoria.protocol.FamilyDTO;
import escoria.protocol.RoutineSource;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

public class RoutineEditor extends BorderPane {

    private final CoreClient client;

    private final ListView<RoutineSource> routines = new ListView<>();

    private final TextField className = new TextField();
    private final ComboBox<FamilyDTO> family = new ComboBox<>();
    private final TextField inputType = new TextField();
    private final TextField outputType = new TextField();
    private final CheckBox resumable = new CheckBox();
    private final TextArea body = new TextArea();
    private final TextArea diagnostics = new TextArea();

    public RoutineEditor(CoreClient client) {
        this.client = client;

        routines.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(RoutineSource source, boolean empty) {
                super.updateItem(source, empty);
                setText(empty || source == null ? null : source.className());
            }
        });
        routines.getSelectionModel().selectedItemProperty().addListener(
            (observable, previous, source) -> {
                if (source != null) {
                    showSource(source);
                    diagnostics.clear();
                }
            }
        );

        // TODO: Consider an optional simple record generator (see UXDEBT.md).
        // TODO: Add links to Operations, family contracts and local Javadoc.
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
        GridPane.setHgrow(className, Priority.ALWAYS);
        GridPane.setHgrow(inputType, Priority.ALWAYS);
        GridPane.setHgrow(outputType, Priority.ALWAYS);

        var create = new Button("New");
        create.setOnAction(event -> {
            routines.getSelectionModel().clearSelection();
            showSource(new RoutineSource("", null, "", "", false, ""));
            diagnostics.clear();
        });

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
            new HBox(8, save, compile),
            new Label("Compiler diagnostics"), diagnostics
        );
        VBox.setVgrow(body, Priority.ALWAYS);

        var split = new SplitPane(list, editor);
        split.setDividerPositions(0.25);
        setPadding(new Insets(8));
        setCenter(split);

        // Load saved sources asynchronously; no existing connection is required.
        refresh();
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
                    : item.className());
            }
        };
    }

    private RoutineSource readForm() {
        var selected = family.getValue();

        return new RoutineSource(
            className.getText(),
            selected == null ? null : selected.className(),
            inputType.getText(),
            outputType.getText(),
            resumable.isSelected(),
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
        body.setText(source.body());
    }

    private void refresh() {
        request(client::getFamilies, available -> {
            family.getItems().setAll(available);

            request(client::getRoutines, sources -> {
                routines.getSelectionModel().clearSelection();
                routines.getItems().setAll(sources);
            });
        });
    }

    private void save() {
        var source = readForm();
        if (source.className().isBlank()) {
            diagnostics.setText("Enter a class name.");
            return;
        }

        request(() -> {
            client.saveRoutine(source);
            return source;
        }, saved -> {
            showSaved(saved);
            diagnostics.setText("Saved.");
        });
    }

    private void compile() {
        var source = readForm();
        if (source.className().isBlank()) {
            diagnostics.setText("Enter a class name.");
            return;
        }

        request(() -> client.compileRoutine(source), result -> {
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
        routines.getSelectionModel().clearSelection();
        routines.getItems().removeIf(item -> item.className().equals(source.className()));
        routines.getItems().add(source);
        routines.getItems().sort(Comparator.comparing(RoutineSource::className));
        routines.getSelectionModel().select(source);
    }

    private <T> void request(Callable<T> action, Consumer<T> onSuccess) {
        var task = new Task<T>() {
            @Override
            protected T call() throws Exception {
                client.connect();

                try {
                    return action.call();
                } finally {
                    client.disconnect();
                }
            }
        };

        // One editor action at a time; JavaFX event handlers own all UI state.
        setDisable(true);
        task.setOnSucceeded(event -> {
            setDisable(false);
            onSuccess.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            setDisable(false);
            diagnostics.setText(task.getException().toString());
        });

        var thread = new Thread(task, "Routine editor request");
        thread.setDaemon(true);
        thread.start();
    }
}
