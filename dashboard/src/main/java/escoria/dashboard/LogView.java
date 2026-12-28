package escoria.dashboard;

import escoria.protocol.ApplicationPaths;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.util.Duration;
import javafx.scene.control.CheckBox;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

public class LogView extends BorderPane {

    private final ComboBox<Path> files = new ComboBox<>();
    private final ComboBox<String> levelFilter = new ComboBox<>();
    private final TextField searchField = new TextField();
    private final TextArea content = new TextArea();
    private final Label status = new Label();
    private final StringBuilder rawBuffer = new StringBuilder();

    private final CheckBox follow = new CheckBox("Follow");
    private BufferedReader reader;
    private Path openedFile;
    private boolean observing;
    private boolean loading;

    private final Timeline timer = new Timeline(
        new KeyFrame(Duration.millis(500), event -> refresh())
    );

    public LogView() {
        content.setEditable(false);
        content.setMinHeight(0);
        follow.setSelected(true);
        follow.setMinWidth(Region.USE_PREF_SIZE);

        files.setCellFactory(view -> logFileCell());
        files.setButtonCell(logFileCell());
        files.setMaxWidth(Double.MAX_VALUE);
        files.setMinWidth(0);
        HBox.setHgrow(files, Priority.ALWAYS);
        files.setOnAction(event -> readLog());

        var refresh = new Button("Refresh");
        refresh.setMinWidth(Region.USE_PREF_SIZE);
        refresh.setOnAction(event -> refresh());

        levelFilter.getItems().addAll("All levels", "WARNING+", "SEVERE");
        levelFilter.setValue("All levels");
        levelFilter.setMinWidth(Region.USE_PREF_SIZE);
        levelFilter.setOnAction(event -> renderFilteredLog());

        searchField.setPromptText("Filter logs…");
        searchField.setPrefColumnCount(16);
        searchField.textProperty().addListener((o, prev, val) -> renderFilteredLog());

        var toolbar = new HBox(8, files, levelFilter, searchField, refresh, follow);
        toolbar.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        toolbar.setPadding(new Insets(0, 0, 6, 0));

        setMinHeight(0);
        setPadding(new Insets(8));
        setTop(toolbar);
        setCenter(content);
        setBottom(status);

        timer.setCycleCount(Timeline.INDEFINITE);
    }

    private ListCell<Path> logFileCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(Path path, boolean empty) {
                super.updateItem(path, empty);
                if (empty || path == null) {
                    setText(null);
                    setTooltip(null);
                } else {
                    setText(path.getFileName().toString());
                    setTooltip(new Tooltip(path.toString()));
                }
            }
        };
    }

    public void setObserving(boolean observing) {
        this.observing = observing;
        if (observing) {
            refresh();
            timer.play();
        } else {
            timer.stop();
            if (!loading) {
                closeReader();
            }
        }
    }

    private void refresh() {
        if (!observing || loading) {
            return;
        }

        var task = new Task<List<Path>>() {
            @Override
            protected List<Path> call() throws Exception {
                if (!Files.isDirectory(ApplicationPaths.LOGS)) {
                    return List.of();
                }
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

        loading = true;
        task.setOnSucceeded(event -> {
            loading = false;
            if (!observing) {
                closeReader();
                return;
            }

            var available = task.getValue();
            var selected = files.getValue();
            if (!available.equals(files.getItems())) {
                files.setOnAction(null);
                files.getItems().setAll(available);
                if (available.contains(selected)) {
                    files.setValue(selected);
                } else if (!available.isEmpty()) {
                    files.getSelectionModel().selectFirst();
                } else {
                    files.setValue(null);
                }
                files.setOnAction(action -> readLog());
            }
            readLog();
        });

        task.setOnFailed(event -> {
            loading = false;
            status.setText(task.getException().toString());
            if (!observing) {
                closeReader();
            }
        });
        start(task);
    }

    private void readLog() {
        if (!observing || loading) {
            return;
        }

        var selected = files.getValue();
        if (selected == null) {
            closeReader();
            rawBuffer.setLength(0);
            content.clear();
            status.setText("No log files.");
            return;
        }

        boolean replace = !selected.equals(openedFile);
        var task = new Task<String>() {
            @Override
            protected String call() throws Exception {
                if (replace) {
                    if (reader != null) {
                        reader.close();
                    }
                    reader = Files.newBufferedReader(selected);
                }

                var text = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    text.append(line).append('\n');
                }
                return text.toString();
            }
        };

        loading = true;
        task.setOnSucceeded(event -> {
            loading = false;
            openedFile = selected;
            if (!observing) {
                closeReader();
                return;
            }
            if (!selected.equals(files.getValue())) {
                closeReader();
                readLog();
                return;
            }
            if (replace) {
                rawBuffer.setLength(0);
                rawBuffer.append(task.getValue());
                renderFilteredLog();
            } else if (!task.getValue().isEmpty()) {
                rawBuffer.append(task.getValue());
                if (isFiltering()) {
                    renderFilteredLog();
                } else {
                    append(task.getValue());
                }
            }
            if (follow.isSelected()) {
                content.positionCaret(content.getLength());
            }
            status.setText("");
        });

        task.setOnFailed(event -> {
            loading = false;
            closeReader();
            status.setText(task.getException().toString());
        });
        start(task);
    }

    private boolean isFiltering() {
        String level = levelFilter.getValue();
        String query = searchField.getText() == null ? "" : searchField.getText().strip();
        return !query.isEmpty() || (level != null && !"All levels".equals(level));
    }

    private void renderFilteredLog() {
        double scrollTop = content.getScrollTop();
        double scrollLeft = content.getScrollLeft();
        if (!isFiltering()) {
            content.setText(rawBuffer.toString());
        } else {
            String level = levelFilter.getValue();
            String query = searchField.getText() == null ? "" : searchField.getText().strip().toLowerCase(Locale.ROOT);
            var filtered = new StringBuilder();
            String raw = rawBuffer.toString();
            for (String line : raw.split("\n", -1)) {
                if (line.isEmpty()) continue;
                if ("SEVERE".equals(level) && !line.contains("SEVERE")) continue;
                if ("WARNING+".equals(level) && !line.contains("WARNING") && !line.contains("SEVERE")) continue;
                if (!query.isEmpty() && !line.toLowerCase(Locale.ROOT).contains(query)) continue;
                filtered.append(line).append('\n');
            }
            content.setText(filtered.toString());
        }
        if (follow.isSelected()) {
            content.positionCaret(content.getLength());
        } else {
            content.setScrollTop(scrollTop);
            content.setScrollLeft(scrollLeft);
        }
    }

    private void append(String text) {
        double scrollTop = content.getScrollTop();
        double scrollLeft = content.getScrollLeft();
        int anchor = content.getAnchor();
        int caret = content.getCaretPosition();

        content.appendText(text);
        if (!follow.isSelected()) {
            content.selectRange(anchor, caret);
            content.setScrollTop(scrollTop);
            content.setScrollLeft(scrollLeft);
        }
    }

    private void closeReader() {
        try {
            if (reader != null) {
                reader.close();
            }
        } catch (IOException failure) {
            status.setText(failure.toString());
        } finally {
            reader = null;
            openedFile = null;
        }
    }

    private void start(Task<?> task) {
        var thread = new Thread(task, "Log inspection");
        thread.setDaemon(true);
        thread.start();
    }

}
