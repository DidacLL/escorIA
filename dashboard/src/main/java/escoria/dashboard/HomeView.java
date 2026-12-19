package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.OperationDTO;

import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;

/**
 * Direct discovery and execution of available Operations and Routines.
 */
public class HomeView extends BorderPane {

    private final ListView<OperationDTO> operations =
        new ListView<>();

    private final Label className = new Label();
    private final Label inputType = new Label();
    private final Label outputType = new Label();
    private final Label families = new Label();
    private final Label status = new Label();
    private final OperationInput input = new OperationInput();
    private final Button run = new Button("Run");
    private final TextArea result = new TextArea();

    public HomeView() {

        operations.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(
                OperationDTO operation, boolean empty
            ) {
                super.updateItem(operation, empty);

                setText(empty || operation == null
                    ? null
                    : operation.className());
            }
        });

        operations.getSelectionModel()
            .selectedItemProperty()
            .addListener((observable, previous, selected) ->
                showOperation(selected));

        var refresh = new Button("Refresh");
        refresh.setOnAction(event -> refresh());

        var discovery = new BorderPane();
        discovery.setTop(refresh);
        discovery.setCenter(operations);

        run.setDisable(true);
        run.setOnAction(event -> execute());

        result.setEditable(false);
        result.setPrefRowCount(5);

        var details = new VBox(8,
            new Label("Operation"), className,
            new Label("Input type"), inputType,
            new Label("Output type"), outputType,
            new Label("Families"), families,
            new Label("Input"), input,
            run,
            new Label("Execution"), result
        );

        details.setPadding(new Insets(8));

        var split = new SplitPane(discovery, details);
        split.setDividerPositions(0.35);

        setPadding(new Insets(8));
        setCenter(split);
        setBottom(status);

        refresh();
    }

    private void showOperation(OperationDTO operation) {
        className.setText(operation == null
            ? "" : operation.className());

        inputType.setText(operation == null
            ? "" : operation.inputType());

        outputType.setText(operation == null
            ? "" : operation.outputType());

        families.setText(operation == null
            ? "" : String.join(", ", operation.families()));

        input.show(operation == null
            ? null : operation.inputType());

        run.setDisable(!input.isSupported());
        result.clear();
    }

    private void refresh() {
        var task = CoreRequest.create(CoreClient::getOperations);

        setDisable(true);
        status.setText("Loading Operations...");

        task.setOnSucceeded(event -> {
            operations.getItems().setAll(task.getValue());
            setDisable(false);
            status.setText("");
        });

        task.setOnFailed(event -> {
            setDisable(false);
            status.setText(task.getException().toString());
        });

        var thread = new Thread(task, "Operation discovery");
        thread.setDaemon(true);
        thread.start();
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
        } catch (NumberFormatException failure) {
            status.setText("Invalid numeric input.");
            return;
        }

        var task = CoreRequest.create(client ->
            client.run(operation.className(), value)
        );

        setDisable(true);
        status.setText("Submitting Run...");

        task.setOnSucceeded(event -> {
            result.setText(
                "Run: " + task.getValue()
                + "\nSee Activity for execution results."
            );

            setDisable(false);
            status.setText("");
        });

        task.setOnFailed(event -> {
            setDisable(false);
            status.setText(task.getException().toString());
        });

        var thread = new Thread(task, "Operation request");
        thread.setDaemon(true);
        thread.start();
    }

    // TODO: Support structured inputs following PRQ-001.

    // TODO: Present recorded outputs directly in Home.
}
