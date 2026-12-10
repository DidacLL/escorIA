package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SplitPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.Collections;
import java.util.function.Consumer;

import static escoria.dashboard.DashboardControls.*;

final class PlaygroundView extends SplitPane {
    private final DashboardSession session;
    private final InvocationPane invocation;
    private final ExecutionInspector inspector;
    private final ListView<String> runs = new ListView<>();
    private final BorderPane observation = new BorderPane();
    private final Consumer<String> open;
    private final Consumer<String> notice;
    private long comparisonRequest;

    PlaygroundView(DashboardSession session, InvocationPane invocation, ExecutionInspector inspector,
                   Consumer<String> open, Consumer<String> notice) {
        this.session = session;
        this.invocation = invocation;
        this.inspector = inspector;
        this.open = open;
        this.notice = notice;
        setOrientation(Orientation.VERTICAL);
        var browser = new CallableBrowser(session, false, (target, context) -> invocation.select(target, context, null));
        var remove = new Button("Remove");
        var inspect = new Button("Inspect");
        var compare = new Button("Compare selected runs");
        compare.setId("compare-runs");
        runs.setId("selected-runs");
        runs.setAccessibleText("Selected runs");
        runs.setPlaceholder(text("Add runs from Activity or an invocation."));
        runs.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(String id, boolean empty) {
                super.updateItem(id, empty);
                setText(empty || id == null ? null : name(id));
            }
        });
        VBox.setVgrow(runs, Priority.ALWAYS);
        remove.disableProperty().bind(runs.getSelectionModel().selectedItemProperty().isNull());
        inspect.disableProperty().bind(remove.disableProperty().or(session.connectedProperty().not()));
        compare.disableProperty().bind(javafx.beans.binding.Bindings.size(runs.getItems()).lessThan(2)
                .or(session.connectedProperty().not()));
        remove.setOnAction(event -> runs.getItems().remove(runs.getSelectionModel().getSelectedItem()));
        inspect.setOnAction(event -> this.open.accept(runs.getSelectionModel().getSelectedItem()));
        compare.setOnAction(event -> compare());
        var tray = page(heading("Selected runs"), runs, new HBox(6, inspect, remove), compare);
        var controls = new SplitPane(page(heading("Callable browser"), browser), scroll(invocation), tray);
        controls.setDividerPositions(0.25, 0.72);
        getItems().addAll(controls, observation);
        setDividerPositions(0.52);
        observation.setCenter(inspector);
        session.executions.addListener((property, previous, current) -> {
            runs.refresh();
            invocation.updateExecutionState(current);
        });
    }

    void open(CallableTarget target, JsonNode input) {
        invocation.select(target, null, input);
    }

    void addRun(String id) {
        if (!runs.getItems().contains(id)) runs.getItems().add(id);
        runs.getSelectionModel().select(id);
    }

    boolean showingInspector() { return observation.getCenter() == inspector; }

    void showInspector() {
        comparisonRequest++;
        observation.setCenter(inspector);
    }

    private void compare() {
        var ids = java.util.List.copyOf(runs.getItems());
        if (ids.size() < 2) return;
        long request = ++comparisonRequest;
        observation.setCenter(page(text("Loading recorded runs…")));
        var inspections = new ArrayList<JsonNode>(Collections.nCopies(ids.size(), null));
        for (int i = 0; i < ids.size(); i++) {
            int position = i;
            session.inspect(ids.get(position), result -> {
                if (request != comparisonRequest) return;
                inspections.set(position, result);
                if (inspections.stream().noneMatch(java.util.Objects::isNull)) {
                    Node comparison = ComparisonView.render(inspections, session.catalog());
                    observation.setCenter(comparison);
                }
            }, error -> {
                if (request != comparisonRequest) return;
                comparisonRequest++;
                observation.setCenter(page(text(error)));
                notice.accept(error);
            });
        }
    }

    private String name(String id) {
        for (var execution : session.executions.get()) {
            if (execution.path("executionId").asText().equals(id)) {
                return execution.path("name").asText() + " · " + when(execution.path("startedAt").asText());
            }
        }
        return id;
    }
}
