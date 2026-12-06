package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;

import static escoria.dashboard.DashboardControls.*;

final class ActivityView extends SplitPane {
    private final DashboardSession session;
    private final Consumer<String> inspect;
    private final Consumer<String> compare;
    private final ListView<JsonNode> current = new ListView<>();
    private final ListView<JsonNode> recorded = new ListView<>();
    private final TextField search = new TextField();
    private final CheckBox failures = new CheckBox("Failures only");
    private final Label observation = text("");
    private final VBox questions = new VBox(8);
    private final QuestionCards cards;
    private String selectedId;

    ActivityView(DashboardSession session, ExecutionInspector inspector, QuestionCards cards,
                 Consumer<String> inspect, Consumer<String> compare) {
        this.session = session;
        this.cards = cards;
        this.inspect = inspect;
        this.compare = compare;
        search.setPromptText("Filter by name or ID");
        search.setAccessibleText("Filter executions");
        current.setId("current-executions");
        recorded.setId("recorded-executions");
        current.setPlaceholder(text("No current work."));
        recorded.setPlaceholder(text("No recorded work."));
        current.setPrefHeight(170);
        VBox.setVgrow(recorded, Priority.ALWAYS);
        current.setCellFactory(view -> executionCell());
        recorded.setCellFactory(view -> executionCell());
        current.getSelectionModel().selectedItemProperty().addListener((property, previous, row) -> highlight(row));
        recorded.getSelectionModel().selectedItemProperty().addListener((property, previous, row) -> highlight(row));
        search.textProperty().addListener((property, previous, next) -> refresh());
        failures.selectedProperty().addListener((property, previous, next) -> refresh());
        session.executions.addListener((property, previous, next) -> refresh());
        session.connectedProperty().addListener((property, previous, next) -> refresh());
        session.questions.addListener((property, previous, next) -> updateQuestions());
        getItems().addAll(page(search, failures, observation, heading("Current work"), current, questions,
                heading("Recorded work"), recorded), inspector);
        setDividerPositions(0.39);
        refresh();
        updateQuestions();
    }

    private void highlight(JsonNode row) {
        if (row == null) return;
        selectedId = row.path("executionId").asText();
        updateQuestions();
    }

    void select(String id) {
        selectedId = id;
        restoreSelection(current);
        restoreSelection(recorded);
        updateQuestions();
    }

    private void updateQuestions() {
        if (selectedId != null) cards.update(questions, selectedId, true);
        else {
            questions.getChildren().clear();
            questions.setManaged(false);
            questions.setVisible(false);
        }
    }

    private void refresh() {
        var running = new ArrayList<JsonNode>();
        var history = new ArrayList<JsonNode>();
        String query = search.getText().strip().toLowerCase(Locale.ROOT);
        for (var execution : session.executions.get()) {
            if (failures.isSelected() && !execution.path("state").asText().equals("failed")) continue;
            String nameAndId = execution.path("name").asText() + " " + execution.path("operationId").asText();
            if (!nameAndId.toLowerCase(Locale.ROOT).contains(query)) continue;
            (DashboardSession.isActive(execution) ? running : history).add(execution);
        }
        if (!current.getItems().equals(running)) current.getItems().setAll(running);
        if (!recorded.getItems().equals(history)) recorded.getItems().setAll(history);
        restoreSelection(current);
        restoreSelection(recorded);
        current.refresh();
        if (!session.connectedProperty().get() && session.lastObserved() != null) {
            observation.setText("Last observed " + when(session.lastObserved().toString()));
        } else {
            observation.setText("");
        }
        observation.setVisible(!observation.getText().isEmpty());
        observation.setManaged(observation.isVisible());
    }

    private void restoreSelection(ListView<JsonNode> list) {
        for (int i = 0; i < list.getItems().size(); i++) {
            if (list.getItems().get(i).path("executionId").asText().equals(selectedId)) {
                if (list.getSelectionModel().getSelectedIndex() != i) list.getSelectionModel().select(i);
                return;
            }
        }
        list.getSelectionModel().clearSelection();
    }

    private ListCell<JsonNode> executionCell() {
        var open = new Button("Inspect");
        var add = new Button("Add to comparison");
        open.disableProperty().bind(session.connectedProperty().not());
        var title = text("");
        var detail = text("");
        var summary = new VBox(2, title, detail);
        HBox.setHgrow(summary, Priority.ALWAYS);
        var row = new VBox(4, summary, new HBox(6, open, add));
        row.setAlignment(Pos.CENTER_LEFT);
        return new ListCell<>() {
            {
                open.setOnAction(event -> inspect.accept(getItem().path("executionId").asText()));
                add.setOnAction(event -> compare.accept(getItem().path("executionId").asText()));
                setOnMouseClicked(event -> {
                    if (event.getClickCount() == 2 && !isEmpty() && !open.isDisabled()) open.fire();
                });
            }

            @Override
            protected void updateItem(JsonNode execution, boolean empty) {
                super.updateItem(execution, empty);
                if (empty || execution == null) {
                    setGraphic(null);
                    return;
                }
                title.setText(execution.path("name").asText(execution.path("operationId").asText()));
                detail.setText(state(execution) + " · " + when(execution.path("startedAt").asText()));
                setGraphic(row);
            }
        };
    }
}
