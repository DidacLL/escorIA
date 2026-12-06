package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.Consumer;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;
import static escoria.dashboard.DashboardControls.heading;
import static escoria.dashboard.DashboardControls.text;

/** Shared drafts let the same unanswered question be edited from any destination. */
final class QuestionCards {
    private final DashboardSession session;
    private final Consumer<String> inspect;
    private final Map<String, Draft> drafts = new HashMap<>();
    private final Map<VBox, String> inspectorCards = new WeakHashMap<>();

    private record Draft(SimpleStringProperty answer, SimpleStringProperty error, SimpleBooleanProperty sending) {
        Draft() { this(new SimpleStringProperty(""), new SimpleStringProperty(""), new SimpleBooleanProperty()); }
    }

    QuestionCards(DashboardSession session, Consumer<String> inspect) {
        this.session = session;
        this.inspect = inspect;
        session.questions.addListener((property, previous, current) -> {
            drafts.keySet().removeIf(id -> !hasQuestion(current, id));
            inspectorCards.forEach((content, id) -> update(content, id, true));
        });
    }

    private boolean hasQuestion(JsonNode questions, String id) {
        for (var row : questions) if (row.path("interactionId").asText().equals(id)) return true;
        return false;
    }

    void update(VBox content, String executionId, boolean includeHeading) {
        var visible = new java.util.LinkedHashMap<String, JsonNode>();
        for (var question : session.questions.get()) {
            String id = question.path("executionId").asText();
            if (executionId == null || executionId.equals(id)) {
                visible.put(question.path("interactionId").asText(), question);
            }
        }
        var children = content.getChildren();
        children.removeIf(node -> node.getUserData() instanceof String id
                ? !visible.containsKey(id) : visible.isEmpty());
        if (!visible.isEmpty() && includeHeading && (children.isEmpty() || !(children.getFirst() instanceof Label))) {
            children.addFirst(heading("Needs an answer"));
        }
        for (var entry : visible.entrySet()) {
            if (children.stream().anyMatch(node -> entry.getKey().equals(node.getUserData()))) continue;
            var rendered = card(entry.getValue());
            rendered.setUserData(entry.getKey());
            children.add(rendered);
        }
        content.setVisible(!visible.isEmpty());
        content.setManaged(content.isVisible());
    }

    Function<String, Node> inspectorCards() {
        return new Function<>() {
            private final VBox content = new VBox(8);

            @Override
            public Node apply(String executionId) {
                inspectorCards.put(content, executionId);
                update(content, executionId, true);
                return content;
            }
        };
    }

    private Node card(JsonNode question) {
        String interactionId = question.path("interactionId").asText();
        String executionId = question.path("executionId").asText();
        var draft = drafts.computeIfAbsent(interactionId, ignored -> new Draft());
        var label = new Label("Answer");
        var answer = new TextArea(draft.answer().get());
        answer.setId("owner-answer");
        answer.setWrapText(true);
        answer.setPrefRowCount(2);
        answer.textProperty().bindBidirectional(draft.answer());
        label.setLabelFor(answer);
        var send = new Button("Send");
        send.setId("send-owner-answer");
        send.disableProperty().bind(session.connectedProperty().not().or(draft.sending()));
        send.setOnAction(event -> {
            draft.sending().set(true);
            draft.error().set("");
            session.request("interaction.reply",
                    instance.objectNode().put("interactionId", interactionId).put("answer", draft.answer().get()),
                    result -> {
                        draft.sending().set(false);
                        session.refreshWork();
                    }, error -> {
                        draft.sending().set(false);
                        draft.error().set(error);
                        session.refreshWork();
                    });
        });
        var open = new Button("Inspect");
        open.setOnAction(event -> inspect.accept(executionId));
        var error = text("");
        error.textProperty().bind(draft.error());
        error.visibleProperty().bind(draft.error().isNotEmpty());
        error.managedProperty().bind(error.visibleProperty());
        String name = executionName(executionId, question.path("operationId").asText());
        return new VBox(5, text(name), text(question.path("prompt").asText()), label, answer,
                new HBox(8, send, open), error);
    }

    private String executionName(String id, String fallback) {
        for (var execution : session.executions.get()) {
            if (execution.path("executionId").asText().equals(id)) return execution.path("name").asText(fallback);
        }
        return CallableTarget.operation(fallback).name(session.catalog());
    }
}
