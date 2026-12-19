package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.Notification;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * Compact bar displaying pending Core notifications and questions across all Dashboard tabs.
 * Hidden when no notifications are pending; preserves typed replies across polling updates.
 */
public class NotificationsBar extends VBox {

    private final Map<UUID, HBox> rows = new HashMap<>();
    private boolean observing;
    private boolean loading;

    private final Timeline timer = new Timeline(
        new KeyFrame(Duration.millis(500), event -> refresh())
    );

    public NotificationsBar() {
        super(6);
        setPadding(new Insets(8));
        setStyle("-fx-background-color: #f4f6f8; -fx-border-color: #cfd8dc; -fx-border-width: 1 0 0 0;");
        updateVisibility();
        timer.setCycleCount(Timeline.INDEFINITE);
    }

    public void setObserving(boolean observing) {
        this.observing = observing;
        if (observing) {
            refresh();
            timer.play();
        } else {
            timer.stop();
        }
    }

    private void refresh() {
        if (!observing || loading) {
            return;
        }

        var task = CoreRequest.create(CoreClient::getNotifications);
        loading = true;

        task.setOnSucceeded(event -> {
            loading = false;
            sync(task.getValue());
        });
        task.setOnFailed(event -> loading = false);

        var thread = new Thread(task, "Notifications poll");
        thread.setDaemon(true);
        thread.start();
    }

    private void sync(List<Notification> pending) {
        var active = new HashSet<UUID>();

        for (var notification : pending) {
            active.add(notification.id());
            if (!rows.containsKey(notification.id())) {
                var row = buildRow(notification);
                rows.put(notification.id(), row);
                getChildren().add(row);
            }
        }

        rows.entrySet().removeIf(entry -> {
            if (active.contains(entry.getKey())) {
                return false;
            }
            getChildren().remove(entry.getValue());
            return true;
        });

        updateVisibility();
    }

    private HBox buildRow(Notification notification) {
        var text = new Label(notification.message());
        text.setWrapText(true);

        var row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);

        if (notification.expectsReply()) {
            var answer = new TextField();
            answer.setPromptText("Reply...");
            HBox.setHgrow(answer, Priority.ALWAYS);

            var send = new Button("Send");
            Runnable submit = () -> respond(notification.id(), answer.getText(), row);
            send.setOnAction(event -> submit.run());
            answer.setOnAction(event -> submit.run());

            row.getChildren().addAll(text, answer, send);
        } else {
            HBox.setHgrow(text, Priority.ALWAYS);
            var dismiss = new Button("Dismiss");
            dismiss.setOnAction(event -> respond(notification.id(), null, row));
            row.getChildren().addAll(text, dismiss);
        }

        return row;
    }

    private void respond(UUID id, String answer, HBox row) {
        row.setDisable(true);
        var task = CoreRequest.create(client -> {
            client.respondNotification(id, answer);
            return null;
        });

        task.setOnSucceeded(event -> {
            rows.remove(id);
            getChildren().remove(row);
            updateVisibility();
        });
        task.setOnFailed(event -> row.setDisable(false));

        var thread = new Thread(task, "Notification reply");
        thread.setDaemon(true);
        thread.start();
    }

    private void updateVisibility() {
        boolean hasItems = !rows.isEmpty();
        setVisible(hasItems);
        setManaged(hasItems);
    }
}
