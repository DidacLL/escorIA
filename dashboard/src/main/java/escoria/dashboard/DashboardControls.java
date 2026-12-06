package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.VBox;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

final class DashboardControls {
    private static final DateTimeFormatter LOCAL_TIME = DateTimeFormatter.ofPattern("dd MMM, HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private DashboardControls() {}

    static VBox page(Node... children) {
        var page = new VBox(10, children);
        page.setPadding(new Insets(14));
        return page;
    }

    static ScrollPane scroll(Node content) {
        var pane = new ScrollPane(content);
        pane.setFitToWidth(true);
        return pane;
    }

    static Label heading(String title) {
        var label = new Label(title);
        label.setStyle("-fx-font-size: 15px; -fx-font-weight: bold;");
        label.setWrapText(true);
        return label;
    }

    static Label text(String text) {
        var label = new Label(text);
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        return label;
    }

    static void copy(String text) {
        var content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }

    static String when(String timestamp) {
        try {
            return LOCAL_TIME.format(Instant.parse(timestamp));
        } catch (DateTimeParseException invalid) {
            return timestamp;
        }
    }

    static String state(JsonNode execution) {
        return switch (execution.path("state").asText()) {
            case "running" -> "Running";
            case "waitingForAnswer" -> "Waiting for an answer";
            case "returned" -> "Returned";
            case "failed" -> "Failed";
            case "noRecordedEnd" -> "No recorded end";
            default -> execution.path("state").asText();
        };
    }

    static JsonNode rootCall(JsonNode inspection) {
        for (var call : inspection.path("calls")) {
            if (call.path("parentCallId").isNull()) return call;
        }
        return inspection.path("calls").path(0);
    }
}
