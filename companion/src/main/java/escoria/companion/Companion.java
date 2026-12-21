package escoria.companion;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.CoreClient;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.Executors;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

/** Independent everyday frontend for the resident Core. */
public final class Companion extends Application {
    private final java.util.concurrent.ExecutorService requests = Executors.newSingleThreadExecutor(r -> {
        var thread = new Thread(r, "companion-core");
        thread.setDaemon(true);
        return thread;
    });
    private final ComboBox<OperationDTO> operations = new ComboBox<>();
    private final VBox input = new VBox(4);
    private final VBox notices = new VBox(6);
    private final Label status = new Label("Connecting to Core…");
    private final TextArea result = new TextArea();
    private InputForm form;
    private UUID runId;
    private final java.util.Map<UUID, VBox> noticeRows = new HashMap<>();
    private boolean polling;
    private Timeline timer;

    public static void main(String[] args) { launch(args); }

    @Override public void start(Stage stage) {
        var properties = loadSettings();
        stage.setTitle("escorIA Companion");
        stage.setAlwaysOnTop(Boolean.parseBoolean(properties.getProperty("alwaysOnTop", "true")));
        double opacity;
        try { opacity = Double.parseDouble(properties.getProperty("opacity", "1.0")); }
        catch (NumberFormatException ignored) { opacity = 1.0; }
        stage.setOpacity(Math.max(0.3, Math.min(1.0, opacity)));

        var onTop = new CheckBox("Always on top");
        onTop.setSelected(stage.isAlwaysOnTop());
        onTop.selectedProperty().addListener((o, old, selected) -> {
            stage.setAlwaysOnTop(selected);
            saveSettings(stage);
        });
        var transparency = new Slider(0.3, 1.0, stage.getOpacity());
        transparency.setPrefWidth(100);
        transparency.valueProperty().addListener((o, old, selected) -> {
            stage.setOpacity(selected.doubleValue());
            if (!transparency.isValueChanging()) saveSettings(stage);
        });
        transparency.valueChangingProperty().addListener((o, old, changing) -> {
            if (!changing) saveSettings(stage);
        });

        operations.setPromptText("Choose an activity");
        operations.setMaxWidth(Double.MAX_VALUE);
        operations.setCellFactory(view -> operationCell());
        operations.setButtonCell(operationCell());
        operations.valueProperty().addListener((o, old, selected) -> {
            input.getChildren().clear();
            form = selected == null ? null : new InputForm(selected.inputType());
            if (form != null) input.getChildren().add(form);
        });
        var run = new Button("Run");
        run.setOnAction(event -> startRun());
        result.setEditable(false);
        result.setWrapText(true);
        result.setPrefRowCount(5);
        var content = new VBox(8, new HBox(10, onTop, new Label("Opacity"), transparency),
            status, new Label("Activity"), operations, input, run, new Label("Result"), result,
            new Label("Messages"), notices);
        content.setPadding(new Insets(12));
        var scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        stage.setScene(new Scene(scroll, 390, 580));
        stage.setOnHidden(event -> stopPolling());
        stage.show();
        timer = new Timeline(new KeyFrame(Duration.seconds(1), event -> refresh()));
        timer.setCycleCount(Timeline.INDEFINITE);
        timer.play();
        refresh();
    }

    private ListCell<OperationDTO> operationCell() {
        return new ListCell<>() {
            @Override protected void updateItem(OperationDTO item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null :
                    item.title() == null || item.title().isBlank() ? item.className() : item.title());
            }
        };
    }

    private void refresh() {
        if (polling) return;
        polling = true;
        UUID current = runId;
        requests.submit(() -> {
            try {
                var client = new CoreClient();
                try {
                    client.connect();
                    var available = client.getOperations();
                    var pending = client.getNotifications();
                    RunDTO run = current == null ? null : client.getRun(current);
                    Platform.runLater(() -> {
                        polling = false;
                        status.setText("Core connected");
                        if (!operations.getItems().equals(available)) {
                            var selected = operations.getValue();
                            operations.getItems().setAll(available);
                            if (selected != null) available.stream()
                                .filter(op -> op.className().equals(selected.className()))
                                .findFirst().ifPresent(operations::setValue);
                        }
                        showNotifications(pending);
                        if (current != null && current.equals(runId) && run != null) showRun(run);
                    });
                } finally { client.disconnect(); }
            } catch (Exception failure) {
                Platform.runLater(() -> { polling = false; status.setText("Core unavailable"); });
            }
        });
    }

    private void startRun() {
        var selected = operations.getValue();
        if (selected == null || form == null) { status.setText("Choose an activity first"); return; }
        final Object value;
        try { value = form.getValue(); }
        catch (RuntimeException failure) { status.setText("Check the input: " + failure.getMessage()); return; }
        runId = null;
        result.setText("Starting…");
        requests.submit(() -> {
            var client = new CoreClient();
            try {
                client.connect();
                UUID started = client.run(selected.className(), value, "companion");
                Platform.runLater(() -> { runId = started; result.setText("Running…"); });
            } catch (Exception failure) {
                Platform.runLater(() -> result.setText("Could not start: " + failure.getMessage()));
            } finally { try { client.disconnect(); } catch (IOException ignored) {} }
        });
    }

    private void showRun(RunDTO run) {
        if (run.exception() != null) result.setText("Failed: " + run.exception());
        else if (run.finishedAt() == null) result.setText("Running…");
        else if (run.output() == null) result.setText("Completed");
        else result.setText(run.output().isString() ? run.output().asString() : run.output().toPrettyString());
    }

    private void showNotifications(List<Notification> pending) {
        var active = new HashSet<UUID>();
        for (var notification : pending) {
            active.add(notification.id());
            if (noticeRows.containsKey(notification.id())) continue;
            var message = new Label(notification.message());
            message.setWrapText(true);
            var row = new VBox(4, message);
            var answer = new TextField();
            if (notification.expectsReply()) { answer.setPromptText("Your reply"); row.getChildren().add(answer); }
            var send = new Button(notification.expectsReply() ? "Send" : "Dismiss");
            send.setOnAction(event -> {
                send.setDisable(true);
                String reply = notification.expectsReply() ? answer.getText() : null;
                requests.submit(() -> {
                    var client = new CoreClient();
                    try {
                        client.connect();
                        client.respondNotification(notification.id(), reply);
                    } catch (Exception failure) {
                        Platform.runLater(() -> { send.setDisable(false); status.setText("Could not send reply"); });
                    } finally { try { client.disconnect(); } catch (IOException ignored) {} }
                });
            });
            row.getChildren().add(send);
            noticeRows.put(notification.id(), row);
            notices.getChildren().add(row);
        }
        noticeRows.entrySet().removeIf(entry -> {
            if (active.contains(entry.getKey())) return false;
            notices.getChildren().remove(entry.getValue());
            return true;
        });
    }

    private Properties loadSettings() {
        var settings = new Properties();
        var path = ApplicationPaths.CONFIGURATION.resolve("companion.properties");
        if (Files.isRegularFile(path)) {
            try (var reader = Files.newBufferedReader(path)) { settings.load(reader); }
            catch (IOException ignored) { status.setText("Could not read Companion settings"); }
        }
        return settings;
    }

    private void saveSettings(Stage stage) {
        var path = ApplicationPaths.CONFIGURATION.resolve("companion.properties");
        var settings = new Properties();
        settings.setProperty("alwaysOnTop", Boolean.toString(stage.isAlwaysOnTop()));
        settings.setProperty("opacity", Double.toString(stage.getOpacity()));
        try {
            Files.createDirectories(path.getParent());
            try (var writer = Files.newBufferedWriter(path)) { settings.store(writer, "Companion window"); }
        } catch (IOException failure) { status.setText("Could not save Companion settings"); }
    }

    private void stopPolling() {
        if (timer != null) timer.stop();
        requests.shutdownNow();
    }
}
