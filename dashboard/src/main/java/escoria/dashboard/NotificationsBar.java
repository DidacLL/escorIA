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
import javafx.scene.control.ScrollPane;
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

    private record NotificationRow(HBox box, Label messageLabel) {}

    private final Map<UUID, NotificationRow> rows = new HashMap<>();
    private final HashSet<UUID> submitting = new HashSet<>();
    private final VBox queue = new VBox(6);
    private final ScrollPane scroll = new ScrollPane(queue);
    private final Label connectionStatus = new Label();
    private boolean observing;
    private boolean loading;
    private boolean reachable;

    private final Timeline timer = new Timeline(
        new KeyFrame(Duration.millis(500), event -> refresh())
    );

    public NotificationsBar() {
        super(6);
        setPadding(new Insets(8));
        getStyleClass().add("dashboard-notifications");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setMinHeight(0);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        setMinHeight(0);

        connectionStatus.setWrapText(true);
        connectionStatus.getStyleClass().add("dashboard-error-text");
        connectionStatus.setVisible(false);
        connectionStatus.setManaged(false);

        getChildren().addAll(connectionStatus, scroll);
        updateVisibility();
        timer.setCycleCount(Timeline.INDEFINITE);
    }

    public void setAvailableHeight(javafx.beans.value.ObservableNumberValue height) {
        // Reserve most of the window for Dashboard navigation and content.
        maxHeightProperty().bind(javafx.beans.binding.Bindings.multiply(height, 0.3));
        prefHeightProperty().bind(javafx.beans.binding.Bindings.min(
            maxHeightProperty(), javafx.beans.binding.Bindings.createDoubleBinding(
                () -> queue.prefHeight(scroll.getViewportBounds().getWidth())
                    + getInsets().getTop() + getInsets().getBottom()
                    + scroll.getInsets().getTop() + scroll.getInsets().getBottom()
                    + (connectionStatus.isManaged()
                        ? connectionStatus.prefHeight(getWidth()) + getSpacing() : 0),
                queue.layoutBoundsProperty(), scroll.viewportBoundsProperty(),
                widthProperty(), connectionStatus.managedProperty(), connectionStatus.textProperty()
            )
        ));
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
            reachable = true;
            setConnectionStatus(null);
            sync(task.getValue());
        });
        task.setOnFailed(event -> {
            loading = false;
            reachable = false;
            setConnectionStatus("Core is not reachable; pending replies cannot currently be sent.");
            setReplyControlsAvailable(false);
        });

        CoreRequest.execute(task);
    }

    void sync(List<Notification> pending) {
        var active = new HashSet<UUID>();

        for (var notification : pending) {
            active.add(notification.id());
            var existing = rows.get(notification.id());
            if (existing == null) {
                var row = buildRow(notification);
                rows.put(notification.id(), row);
                queue.getChildren().add(row.box());
            } else if (!java.util.Objects.equals(existing.messageLabel().getText(), notification.message())) {
                existing.messageLabel().setText(notification.message());
            }
        }

        rows.entrySet().removeIf(entry -> {
            if (active.contains(entry.getKey())) {
                return false;
            }
            submitting.remove(entry.getKey());
            queue.getChildren().remove(entry.getValue().box());
            return true;
        });

        setReplyControlsAvailable(true);
        updateVisibility();
    }

    private NotificationRow buildRow(Notification notification) {
        var row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);

        var content = new VBox(3);
        content.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(content, Priority.ALWAYS);

        if (notification.runId() != null) {
            var origin = new Label("Run " + notification.runId());
            origin.getStyleClass().add("dashboard-muted");
            content.getChildren().add(origin);
        }

        var message = new Label(notification.message());
        message.setWrapText(true);
        content.getChildren().add(message);

        if (notification.expectsReply()) {
            var answer = new TextField();
            answer.setPromptText("Reply...");
            HBox.setHgrow(answer, Priority.ALWAYS);

            var send = new Button("Send");
            Runnable submit = () -> respond(notification.id(), answer.getText(), row);
            send.setOnAction(event -> submit.run());
            answer.setOnAction(event -> submit.run());

            content.getChildren().add(new HBox(8, answer, send));
        } else {
            var dismiss = new Button("Dismiss");
            dismiss.setOnAction(event -> respond(notification.id(), null, row));
            content.getChildren().add(dismiss);
        }

        row.getChildren().add(content);
        return new NotificationRow(row, message);
    }

    private void respond(UUID id, String answer, HBox row) {
        if (!reachable) {
            setConnectionStatus("Core is not reachable; pending replies cannot currently be sent.");
            return;
        }
        if (!submitting.add(id)) {
            return;
        }

        row.setDisable(true);
        var task = CoreRequest.create(client -> {
            client.respondNotification(id, answer);
            return null;
        });

        task.setOnSucceeded(event -> {
            submitting.remove(id);
            rows.remove(id);
            queue.getChildren().remove(row);
            setConnectionStatus(null);
            updateVisibility();
        });
        task.setOnFailed(event -> {
            submitting.remove(id);
            reachable = false;
            setConnectionStatus("Reply could not be sent: " + task.getException().getMessage());
            setReplyControlsAvailable(false);
        });

        CoreRequest.execute(task);
    }

    private void setReplyControlsAvailable(boolean available) {
        for (var entry : rows.entrySet()) {
            entry.getValue().box().setDisable(!available || submitting.contains(entry.getKey()));
        }
    }

    private void setConnectionStatus(String message) {
        connectionStatus.setText(message == null ? "" : message);
        boolean visible = message != null && !message.isBlank() && !rows.isEmpty();
        connectionStatus.setVisible(visible);
        connectionStatus.setManaged(visible);
    }

    private void updateVisibility() {
        boolean hasItems = !rows.isEmpty();
        setVisible(hasItems);
        setManaged(hasItems);
    }
}
