package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.OperationDTO;

import java.util.List;

import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SplitPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;

/**
 * Direct discovery and execution of available Operations and Routines.
 */
public class HomeView extends BorderPane {

    private final CoreClient client;

    private final ListView<OperationDTO> operations =
        new ListView<>();

    private final Label className = new Label();
    private final Label inputType = new Label();
    private final Label outputType = new Label();
    private final Label families = new Label();
    private final Label status = new Label();

    public HomeView(CoreClient client) {
        this.client = client;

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

        var details = new VBox(8,
            new Label("Operation"), className,
            new Label("Input type"), inputType,
            new Label("Output type"), outputType,
            new Label("Families"), families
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
    }

    private void refresh() {
        var task = new Task<List<OperationDTO>>() {
            @Override
            protected List<OperationDTO> call()
                throws Exception {

                client.connect();

                try {
                    return client.getOperations();
                } finally {
                    client.disconnect();
                }
            }
        };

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

    // TODO: Construct input controls according to the
    // selected Operation's actual input contract.

    // TODO: Invoke the selected Operation and present
    // its recorded Run output.
}
