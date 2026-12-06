package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static escoria.dashboard.DashboardControls.*;

final class HomeView extends SplitPane {
    private final DashboardSession session;
    private final DashboardPreferences preferences;
    private final InvocationPane invocation;
    private final Consumer<String> inspect;
    private final Consumer<String> notice;
    private final Consumer<CallableTarget> configureTarget;
    private final FlowPane pins = new FlowPane(6, 6);
    private final VBox questions = new VBox(8);
    private final VBox ongoing = new VBox(6);
    private final VBox recent = new VBox(6);
    private final Label status = text("");
    private final ScrollPane welcomeScroll;
    private final Map<String, String> summaries = new HashMap<>();
    private final Set<String> loading = new HashSet<>();
    private boolean editingPins;

    HomeView(DashboardSession session, DashboardPreferences preferences, InvocationPane invocation,
             QuestionCards cards, Consumer<String> inspect, Runnable allActivity, Runnable configure,
             Consumer<CallableTarget> configureTarget, Consumer<String> notice) {
        this.session = session;
        this.preferences = preferences;
        this.invocation = invocation;
        this.inspect = inspect;
        this.notice = notice;
        this.configureTarget = configureTarget;
        var browser = new CallableBrowser(session, true, (target, context) -> open(target, context, null));
        var browse = button("Browse functionality", browser::browse);
        var edit = new Button("Edit preferred actions");
        edit.setOnAction(event -> {
            editingPins = !editingPins;
            edit.setText(editingPins ? "Done" : "Edit preferred actions");
            refreshPins();
        });
        edit.visibleProperty().bind(pins.visibleProperty());
        edit.managedProperty().bind(pins.visibleProperty());
        var welcome = page(heading("What would you like to do?"), browser,
                new HBox(8, heading("Preferred actions"), edit), pins, browse, questions,
                heading("Ongoing work"), text("Work continues if you close this window."), ongoing,
                new HBox(8, heading("Recent outcomes"), button("All activity", allActivity)),
                recent, status, button("Configure", configure));
        welcomeScroll = scroll(welcome);
        getItems().addAll(welcomeScroll, scroll(invocation));
        setDividerPositions(0.52);
        session.catalog.addListener((property, previous, current) -> {
            refreshPins();
            refreshStatus();
        });
        session.statusProperty().addListener((property, previous, current) -> refreshStatus());
        session.questions.addListener((property, previous, current) -> cards.update(questions, null, true));
        session.executions.addListener((property, previous, current) -> refreshWork());
        session.connectedProperty().addListener((property, previous, current) -> refreshWork());
        refreshPins();
        refreshStatus();
        refreshWork();
        cards.update(questions, null, true);
    }

    void showQuestions() {
        if (questions.getChildren().isEmpty()) return;
        Platform.runLater(() -> {
            var pane = welcomeScroll.getContent();
            double range = pane.getBoundsInLocal().getHeight() - welcomeScroll.getViewportBounds().getHeight();
            if (range > 0) {
                double offset = pane.sceneToLocal(questions.localToScene(0, 0)).getY();
                welcomeScroll.setVvalue(Math.clamp(offset / range, 0, 1));
            }
        });
    }

    void open(CallableTarget target, String context, JsonNode input) {
        invocation.select(target, context, input);
        invocation.pinAvailable(!preferences.pins().contains(target));
    }

    private void refreshPins() {
        var targets = preferences.pins();
        pins.getChildren().clear();
        for (int i = 0; i < targets.size(); i++) {
            var target = targets.get(i);
            boolean usable = target.available(session.catalog());
            var name = target.name(session.catalog());
            var action = button(name + (usable ? "" : " · Unavailable"), () -> open(target, null, null));
            if (usable && !editingPins) {
                pins.getChildren().add(action);
                continue;
            }
            var controls = new HBox(5, action, button("Remove", () -> {
                var updated = new ArrayList<>(preferences.pins());
                if (updated.remove(target)) savePins(updated);
            }));
            if (!usable) controls.getChildren().add(button("Open in Configuration", () -> configureTarget.accept(target)));
            if (editingPins) {
                var earlier = button("Move earlier", () -> movePin(target, -1));
                var later = button("Move later", () -> movePin(target, 1));
                earlier.setDisable(i == 0);
                later.setDisable(i == targets.size() - 1);
                controls.getChildren().addAll(earlier, later);
            }
            pins.getChildren().add(controls);
        }
        pins.setVisible(!pins.getChildren().isEmpty());
        pins.setManaged(pins.isVisible());
        invocation.pinAvailable(invocation.target() != null && !preferences.pins().contains(invocation.target()));
    }

    void addPin(CallableTarget target) {
        if (preferences.pins().contains(target)) return;
        var updated = new ArrayList<>(preferences.pins());
        updated.add(target);
        savePins(updated);
    }

    private void movePin(CallableTarget target, int offset) {
        var updated = new ArrayList<>(preferences.pins());
        int position = updated.indexOf(target);
        int next = position + offset;
        if (position < 0 || next < 0 || next >= updated.size()) return;
        updated.remove(position);
        updated.add(next, target);
        savePins(updated);
    }

    private void savePins(List<CallableTarget> updated) {
        try {
            preferences.setPins(updated);
            refreshPins();
        } catch (IOException failure) {
            notice.accept(DashboardSession.message(failure));
        }
    }

    private void refreshStatus() {
        if (!session.connectedProperty().get()) {
            status.setText(session.status());
            return;
        }
        var available = new ArrayList<JsonNode>();
        var all = session.catalog().path("operations");
        all.forEach(operation -> {
            if (operation.path("available").asBoolean()) available.add(operation);
        });
        var engines = new ArrayList<String>();
        String[][] groups = {{"E5", ".e5"}, {"Qwen", ".qwen"}, {"OCR", "recognition.ocr."},
                {"Speech", "recognition.speech."}};
        for (var group : groups) {
            for (var operation : all) {
                if (operation.path("operationId").asText().contains(group[1])) {
                    boolean active = available.stream().anyMatch(row -> row.path("operationId").asText().contains(group[1]));
                    engines.add(group[0] + (active ? " available" : " unavailable"));
                    break;
                }
            }
        }
        status.setText(session.status() + " · " + available.size() + " callable actions"
                + (engines.isEmpty() ? "" : " · " + String.join(" · ", engines)));
    }

    private void refreshWork() {
        ongoing.getChildren().clear();
        recent.getChildren().clear();
        var recentIds = new HashSet<String>();
        invocation.updateExecutionState(session.executions.get());
        for (var execution : session.executions.get()) {
            String id = execution.path("executionId").asText();
            String title = execution.path("name").asText(execution.path("operationId").asText());
            if (DashboardSession.isActive(execution)) {
                String observed = session.connectedProperty().get() ? state(execution)
                        : session.lastObserved() == null ? "Disconnected"
                        : "Last observed " + when(session.lastObserved().toString());
                ongoing.getChildren().add(row(title, observed, id, "Inspect"));
            } else if (recentIds.size() < 5) {
                recentIds.add(id);
                recent.getChildren().add(row(title, summaries.getOrDefault(id, state(execution)), id, "Details"));
                if (session.connectedProperty().get() && !summaries.containsKey(id) && loading.add(id)) {
                    session.inspect(id, reply -> {
                        loading.remove(id);
                        var call = rootCall(reply);
                        summaries.put(id, call.isMissingNode() ? state(execution)
                                : OutcomeView.summary(execution.path("operationId").asText(), call));
                        refreshWork();
                    }, failure -> {
                        loading.remove(id);
                        summaries.put(id, state(execution));
                    });
                }
            }
        }
        summaries.keySet().retainAll(recentIds);
        if (ongoing.getChildren().isEmpty()) ongoing.getChildren().add(text("No ongoing work."));
        if (recent.getChildren().isEmpty()) recent.getChildren().add(text("No recorded outcomes."));
    }

    private HBox row(String title, String detail, String id, String label) {
        var open = button(label, () -> inspect.accept(id));
        open.disableProperty().bind(session.connectedProperty().not());
        return new HBox(8, new VBox(2, text(title), text(detail)), open);
    }

    private static Button button(String title, Runnable action) {
        var button = new Button(title);
        button.setOnAction(event -> action.run());
        return button;
    }
}
