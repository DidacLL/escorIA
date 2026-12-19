package escoria.dashboard;

import escoria.protocol.ApplicationPaths;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;

public class LogView extends BorderPane {

    private final ComboBox<Path> files = new ComboBox<>();
    private final TextArea content = new TextArea();
    private final Label status = new Label();

    public LogView() {
        content.setEditable(false);

        files.setOnAction(event -> readLog());

        var refresh = new Button("Refresh");
        refresh.setOnAction(event -> refresh());

        setPadding(new Insets(8));
        setTop(new HBox(8, files, refresh));
        setCenter(content);
        setBottom(status);

        refresh();
    }

    private void refresh() {
        var selected = files.getValue();

        var task = new Task<List<Path>>() {
            @Override
            protected List<Path> call() throws Exception {
                try (var paths = Files.list(ApplicationPaths.LOGS)) {
                    return paths
                        .filter(Files::isRegularFile)
                        .filter(path -> path.getFileName()
                            .toString().endsWith(".log"))
                        .sorted()
                        .toList();
                }
            }
        };

        setDisable(true);
        status.setText("Loading logs...");

        task.setOnSucceeded(event -> {
            files.setOnAction(null);
            files.getItems().setAll(task.getValue());

            setDisable(false);
            status.setText("");

            if (files.getItems().contains(selected)) {
                files.setValue(selected);
            } else if (!files.getItems().isEmpty()) {
                files.getSelectionModel().selectFirst();
            } else {
                files.setValue(null);
                content.clear();
                status.setText("No log files.");
            }

            files.setOnAction(action -> readLog());
            if (files.getValue() != null) {
                readLog();
            }
        });

        task.setOnFailed(event -> {
            setDisable(false);
            status.setText(task.getException().toString());
        });

        start(task);
    }

    private void readLog() {
        var selected = files.getValue();

        if (selected == null) {
            content.clear();
            return;
        }

        var task = new Task<String>() {
            @Override
            protected String call() throws Exception {
                return Files.readString(selected);
            }
        };

        setDisable(true);
        status.setText("Reading log...");

        task.setOnSucceeded(event -> {
            content.setText(task.getValue());
            content.positionCaret(content.getLength());

            setDisable(false);
            status.setText("");
        });

        task.setOnFailed(event -> {
            setDisable(false);
            status.setText(task.getException().toString());
        });

        start(task);
    }

    private void start(Task<?> task) {
        var thread = new Thread(task, "Log inspection");
        thread.setDaemon(true);
        thread.start();
    }
}
