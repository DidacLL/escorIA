package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static escoria.dashboard.DashboardControls.heading;
import static escoria.dashboard.DashboardControls.rootCall;
import static escoria.dashboard.DashboardControls.text;

/** Shared everyday and Playground invocation. Only the core resolves targets and constructs arguments. */
final class InvocationPane extends VBox {
    private final DashboardSession session;
    private final boolean playground;
    private final Consumer<CallableTarget> pin;
    private final Consumer<String> inspect;
    private final Consumer<String> compare;
    private final BiConsumer<String, JsonNode> rememberInput;
    private final Label title = heading("");
    private final Label description = text("");
    private final Label availability = text("");
    private final Label preference = text("");
    private final Label feedback = text("");
    private final ComboBox<String> override = new ComboBox<>();
    private final Label implementationLabel = new Label("Implementation");
    private final VBox input = new VBox(8);
    private final VBox outcome = new VBox(8);
    private final Button run = new Button("Run");
    private final Button options = new Button("Options");
    private final Button addPin = new Button("Add preferred");
    private final Button details = new Button("Details");
    private final Button addComparison = new Button("Add to comparison");
    private final HBox implementations = new HBox(8, implementationLabel, override);
    private CallableTarget target;
    private InputEditor editor;
    private String executionId;
    private boolean advanced;
    private boolean submitting;
    private boolean pinAvailable;

    InvocationPane(DashboardSession session, boolean playground, Consumer<CallableTarget> pin,
                   Consumer<String> inspect, Consumer<String> compare,
                   BiConsumer<String, JsonNode> rememberInput) {
        this.session = session;
        this.playground = playground;
        this.pin = pin;
        this.inspect = inspect;
        this.compare = compare;
        this.rememberInput = rememberInput;
        setSpacing(10);
        setPadding(new javafx.geometry.Insets(14));
        title.setText("Choose an action");
        implementationLabel.setLabelFor(override);
        implementations.setAlignment(Pos.CENTER_LEFT);
        override.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(override, Priority.ALWAYS);
        override.setButtonCell(implementationCell());
        override.setCellFactory(list -> implementationCell());
        options.setOnAction(event -> showOptions());
        addPin.setOnAction(event -> this.pin.accept(target));
        run.setOnAction(event -> invoke());
        run.setId(playground ? "playground-run" : "home-run");
        details.setOnAction(event -> this.inspect.accept(executionId));
        details.disableProperty().bind(session.connectedProperty().not());
        addComparison.setOnAction(event -> this.compare.accept(executionId));
        getChildren().addAll(title, description, availability, preference, implementations, input,
                new HBox(8, run, options, addPin), feedback, outcome, new HBox(8, details, addComparison));
        session.catalog.addListener((property, previous, current) -> refresh());
        session.connectedProperty().addListener((property, previous, current) -> refresh());
        refresh();
    }

    CallableTarget target() { return target; }

    void select(CallableTarget selected, String context, JsonNode savedInput) {
        if (!selected.equals(target)) {
            target = selected;
            advanced = playground;
            submitting = false;
            override.setValue(null);
            editor = null;
            executionId = null;
            feedback.setText("");
            outcome.getChildren().clear();
            input.getChildren().clear();
        }
        refresh();
        if (editor != null && savedInput != null) editor.setInput(savedInput);
        else if (editor != null && context != null) editor.prefill(context);
    }

    void pinAvailable(boolean available) {
        pinAvailable = available;
        refresh();
    }

    private void refresh() {
        boolean hasTarget = target != null;
        visible(run, hasTarget);
        visible(options, hasTarget && !advanced && editor != null);
        visible(addPin, hasTarget && pinAvailable);
        visible(details, executionId != null);
        visible(addComparison, executionId != null && playground);
        visible(implementations, false);
        if (!hasTarget) return;
        var catalog = session.catalog();
        var row = target.metadata(catalog);
        title.setText(target.name(catalog));
        description.setText(row.path("description").asText(""));
        boolean available = target.available(catalog);
        var availableIds = new ArrayList<String>();
        if (target.isFamily()) {
            row.path("availableIds").forEach(id -> availableIds.add(id.asText()));
            String preferred = row.path("preferredId").asText("");
            boolean mustChoose = preferred.isEmpty() && availableIds.size() > 1;
            var choices = new ArrayList<String>();
            choices.add("");
            choices.addAll(availableIds);
            String selection = override.getValue();
            if (!override.getItems().equals(choices)) {
                override.getItems().setAll(choices);
                override.setValue(choices.contains(selection == null ? "" : selection) ? selection : "");
            }
            if (override.getValue() == null) override.setValue("");
            if (preferred.isEmpty()) {
                preference.setText(mustChoose ? "Choose an implementation for this run."
                        : "No saved preference" + (availableIds.size() == 1
                        ? " · " + implementationName(availableIds.getFirst()) : ""));
            } else {
                var preferredRow = CallableTarget.operation(preferred).metadata(catalog);
                preference.setText("Saved preference: " + implementationName(preferred)
                        + (availableIds.contains(preferred) ? "" : " — "
                        + preferredRow.path("reason").asText("Unavailable")));
            }
            visible(implementations, advanced || mustChoose || !availableIds.contains(preferred) && !preferred.isEmpty());
            availability.setText(available ? "" : "No implementation is available for this family.");
        } else {
            availability.setText(available ? "" : row.path("reason").asText("This action is unavailable."));
            preference.setText("");
        }
        visible(description, !description.getText().isEmpty());
        visible(availability, !availability.getText().isEmpty());
        visible(preference, !preference.getText().isEmpty());
        if (editor == null && !target.inputType(catalog).isEmpty()) {
            editor = new InputEditor(session, target.operationId(), target.inputType(catalog), advanced);
            input.getChildren().setAll(editor);
        }
        visible(options, !advanced && editor != null);
        run.setText(actionVerb(target.operationId()));
        run.setDisable(!session.connectedProperty().get() || !available || submitting || editor == null);
        override.setDisable(!session.connectedProperty().get() || availableIds.isEmpty());
    }

    private void showOptions() {
        advanced = true;
        editor.showAdvancedOptions();
        refresh();
    }

    private void invoke() {
        try {
            JsonNode supplied = editor.value();
            var params = target.reference();
            if (target.isFamily() && override.getValue() != null && !override.getValue().isEmpty()) {
                params.put("implementationId", override.getValue());
            }
            params.putObject("arguments").set("input", supplied);
            var expected = editor;
            submitting = true;
            feedback.setText("Submitting…");
            refresh();
            session.invoke(params, id -> {
                rememberInput.accept(id, supplied);
                if (editor == expected) {
                    submitting = false;
                    executionId = id;
                    outcome.getChildren().clear();
                    feedback.setText("Running");
                    refresh();
                }
                session.watch(id, this::showOutcome, failure -> setFeedback(id, failure));
            }, error -> {
                if (editor == expected) {
                    submitting = false;
                    feedback.setText(error);
                    refresh();
                }
            });
        } catch (IllegalArgumentException invalid) {
            feedback.setText(invalid.getMessage());
        }
    }

    void updateExecutionState(JsonNode executions) {
        if (executionId == null || !outcome.getChildren().isEmpty()) return;
        for (var execution : executions) {
            if (executionId.equals(execution.path("executionId").asText()) && DashboardSession.isActive(execution)) {
                feedback.setText(DashboardControls.state(execution));
                return;
            }
        }
    }

    private void showOutcome(JsonNode inspection) {
        var execution = inspection.path("execution");
        if (!execution.path("executionId").asText().equals(executionId)) return;
        var call = rootCall(inspection);
        String id = execution.path("operationId").asText();
        feedback.setText(DashboardControls.state(execution));
        if (!call.isMissingNode()) outcome.getChildren().setAll(OutcomeView.render(id, call, session.catalog()));
    }

    private void setFeedback(String id, String error) {
        if (id.equals(executionId)) feedback.setText(error);
    }

    private String implementationName(String id) { return CallableTarget.operation(id).name(session.catalog()); }

    private ListCell<String> implementationCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(String id, boolean empty) {
                super.updateItem(id, empty);
                setText(empty || id == null ? null : id.isEmpty() ? "Use core selection" : implementationName(id));
            }
        };
    }

    private static String actionVerb(String id) {
        return switch (id) {
            case "files.copy" -> "Copy file";
            case "files.move" -> "Move file";
            case "files.write-text", "files.write-bytes" -> "Write file";
            case "computer.file.open" -> "Open file";
            case "computer.uri.open" -> "Open URI";
            case "computer.program.run" -> "Run program";
            case "computer.apps.launch" -> "Launch application";
            default -> "Run";
        };
    }

    private static void visible(javafx.scene.Node control, boolean showing) {
        control.setManaged(showing);
        control.setVisible(showing);
    }
}
