package escoria.dashboard;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import escoria.protocol.CoreClient;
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

/**
 * JavaFX editor for creating, saving and compiling owner-authored Routines.
 *
 * <p>Must be constructed after {@link CoreClient#connect()} has succeeded. All network calls run
 * off the JavaFX Application Thread via {@link #request(Callable, Consumer)}.
 */
public class RoutineEditor extends BorderPane {

    private final CoreClient client;

    private final ListView<RoutineSource> routines = new ListView<>();

    private final TextField className = new TextField();
    private final ComboBox<String> family = new ComboBox<>();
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

        // TODO: Populate family items from client.getFamilies() and auto-fill/disable inputType & outputType when a family is chosen.
        // TODO: Consider an optional simple record generator in this form for multi-field input/output contracts (see UXDEBT.md).
        // TODO: Add quick links to available Operations, Family contracts and local static Javadoc.
        family.setEditable(true);
        diagnostics.setEditable(false);
        diagnostics.setPrefRowCount(6);

        var fields = new GridPane();
        fields.setHgap(8);
        fields.setVgap(8);
        fields.addRow(0, new Label("Class name"), className);
        fields.addRow(1, new Label("Family"), family);
        fields.addRow(2, new Label("Input type"), inputType);
        fields.addRow(3, new Label("Output type"), outputType);
        fields.addRow(4, new Label("Resumable"), resumable);
        GridPane.setHgrow(className, Priority.ALWAYS);
        GridPane.setHgrow(inputType, Priority.ALWAYS);
        GridPane.setHgrow(outputType, Priority.ALWAYS);

        var create = new Button("New");
        create.setOnAction(event -> {
            routines.getSelectionModel().clearSelection();
            showSource(new RoutineSource("", null, "", "", false, List.of(), ""));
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

        refresh();
    }

    private RoutineSource readForm() {
        String familyName = family.getEditor().getText();

        return new RoutineSource(
            className.getText(),
            familyName == null || familyName.isBlank() ? null : familyName,
            inputType.getText(),
            outputType.getText(),
            resumable.isSelected(),
            List.of(),
            body.getText()
        );
    }

    private void showSource(RoutineSource source) {
        className.setText(source.className());
        family.setValue(source.family());
        family.getEditor().setText(source.family() == null ? "" : source.family());
        inputType.setText(source.inputType());
        outputType.setText(source.outputType());
        resumable.setSelected(source.resumable());
        body.setText(source.body());
    }

    private void refresh() {
        request(client::getRoutines, sources -> {
            routines.getSelectionModel().clearSelection();
            routines.getItems().setAll(sources);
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
            // Core always saves the source before compiling, so update the list regardless of outcome.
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

    /** Runs one CoreClient call on a daemon thread, disabling the editor until it completes. */
    private <T> void request(Callable<T> action, Consumer<T> onSuccess) {
        var task = new Task<T>() {
            @Override
            protected T call() throws Exception {
                return action.call();
            }
        };

        // Serialize editor actions so UI state is only mutated on the JavaFX thread.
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
