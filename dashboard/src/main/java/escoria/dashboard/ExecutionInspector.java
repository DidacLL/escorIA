package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/** An execution's actual call tree and selected call. */
final class ExecutionInspector extends BorderPane {
    private final DashboardSession session;
    private final Consumer<String> addComparison;
    private final Consumer<String> rerun;
    private final Consumer<String> bookmark;
    private final Function<String, Node> questionCards;
    private final Label title = new Label();
    private final Label observationProblems = OutcomeView.notice("");
    private final BorderPane questions = new BorderPane();
    private final TreeTableView<JsonNode> tree = new TreeTableView<>();
    private final ScrollPane detail = new ScrollPane();
    private final LinkedHashMap<String, TreeItem<JsonNode>> items = new LinkedHashMap<>();
    private final Button compare = new Button("Add to comparison");
    private final Button runAgain = new Button("Run again");
    private final BooleanProperty canRerun = new SimpleBooleanProperty();
    private String executionId = "";
    private JsonNode shownCall;
    private boolean updating;

    ExecutionInspector(DashboardSession session, Consumer<String> addComparison, Consumer<String> rerun,
                       Consumer<String> bookmark, Function<String, Node> questionCards) {
        this.session = session;
        this.addComparison = addComparison;
        this.rerun = rerun;
        this.bookmark = bookmark;
        this.questionCards = questionCards;
        title.setStyle("-fx-font-size: 15px; -fx-font-weight: bold;");
        observationProblems.managedProperty().bind(observationProblems.visibleProperty());
        observationProblems.setVisible(false);
        var actions = new HBox(8, compare, runAgain);
        compare.setDisable(true);
        runAgain.disableProperty().bind(canRerun.not().or(session.connectedProperty().not()));
        compare.setOnAction(event -> this.addComparison.accept(executionId));
        runAgain.setOnAction(event -> this.rerun.accept(executionId));
        setTop(OutcomeView.group(title, actions, observationProblems, questions));
        configureTree(tree);
        tree.getSelectionModel().selectedItemProperty().addListener((observable, old, selected) -> {
            if (!updating) showCall(selected == null ? null : selected.getValue());
        });
        detail.setFitToWidth(true);
        detail.setContent(OutcomeView.notice("Select an execution to inspect."));
        var layout = new SplitPane(tree, detail);
        layout.setDividerPositions(0.42);
        setCenter(layout);
    }

    void show(JsonNode inspection) {
        var execution = inspection.path("execution");
        var id = execution.path("executionId").asText();
        boolean sameExecution = executionId.equals(id);
        String selectedId = currentSelection();
        var expanded = new LinkedHashSet<String>();
        if (sameExecution) items.forEach((key, item) -> {
            if (item.isExpanded()) expanded.add(key);
        });
        executionId = id;
        title.setText(execution.path("name").asText(execution.path("operationId").asText("Execution")) + " · "
                + OutcomeView.state(execution.path("state").asText()));
        compare.setDisable(id.isEmpty());
        canRerun.set(!id.isEmpty() && !execution.path("operationId").asText().isEmpty());
        var problems = OutcomeView.rows(execution.path("observationProblems")).stream()
                .map(OutcomeView::display).toList();
        observationProblems.setText(String.join("\n", problems));
        observationProblems.setVisible(!problems.isEmpty());
        if (!id.isEmpty()) questions.setCenter(questionCards.apply(id));
        else questions.setCenter(null);

        var calls = OutcomeView.rows(inspection.path("calls"));
        boolean sameShape = sameExecution
                && new ArrayList<>(items.keySet()).equals(calls.stream().map(ExecutionInspector::id).toList());
        if (sameShape) {
            for (var call : calls) {
                var item = items.get(id(call));
                if (!call.equals(item.getValue())) item.setValue(call);
            }
        } else {
            updating = true;
            try {
                items.clear();
                var root = buildTree(calls, items);
                items.forEach((key, item) -> item.setExpanded(!sameExecution || expanded.contains(key)
                        || item.getParent() == root));
                tree.setRoot(root);
                var selected = items.get(selectedId);
                if (selected == null && !root.getChildren().isEmpty()) selected = root.getChildren().getFirst();
                if (selected != null) tree.getSelectionModel().select(selected);
            } finally {
                updating = false;
            }
        }
        var selected = tree.getSelectionModel().getSelectedItem();
        showCall(selected == null ? null : selected.getValue());
    }

    private String currentSelection() {
        var selected = tree.getSelectionModel().getSelectedItem();
        return selected == null ? "" : id(selected.getValue());
    }

    private void showCall(JsonNode call) {
        if (java.util.Objects.equals(shownCall, call)) return;
        shownCall = call;
        if (call == null) {
            detail.setContent(OutcomeView.notice("No call entry recorded yet."));
            return;
        }
        var operation = call.path("operationId").asText();
        var header = new Label(operation + " · " + OutcomeView.state(call.path("state").asText()));
        header.setStyle("-fx-font-weight: bold;");
        var timing = OutcomeView.notice("Inclusive body time: " + OutcomeView.elapsed(call)
                + "\nStarted: " + OutcomeView.display(call.path("startedAt"))
                + "\nEnded: " + OutcomeView.display(call.path("endedAt")));
        var details = OutcomeView.group(header, timing, bookmarkControl(call),
                OutcomeView.section("Actual argument", OutcomeView.argument(call)),
                OutcomeView.section("Outcome", OutcomeView.render(operation, call, session.catalog())),
                OutcomeView.copyButton("Copy call JSON", call.toPrettyString()));
        showEffects(details, call.path("effects"));
        showLogs(details, call.path("logs"));
        boolean sameCall = detail.getContent() instanceof VBox old && id(call).equals(old.getUserData());
        double scroll = detail.getVvalue();
        details.setUserData(id(call));
        detail.setContent(details);
        detail.setVvalue(sameCall ? scroll : 0);
    }

    private Node bookmarkControl(JsonNode call) {
        var paths = new LinkedHashSet<String>();
        String operation = call.path("operationId").asText();
        var input = call.path("input");
        if (Set.of("files.properties", "files.read-bytes", "computer.file.open", "computer.image.read").contains(operation)) {
            addPath(input, paths);
        }
        collectPaths(input, paths);
        collectPaths(call.path("result"), paths);
        if (paths.isEmpty()) return new HBox();
        var choices = new ComboBox<String>();
        choices.getItems().addAll(paths);
        choices.getSelectionModel().selectFirst();
        var add = new Button("Bookmark in Information");
        add.setOnAction(event -> bookmark.accept(choices.getValue()));
        return new HBox(8, choices, add);
    }

    private static void collectPaths(JsonNode value, Set<String> paths) {
        if (value.isObject()) {
            for (var field : value.properties()) {
                if (Set.of("path", "target", "source", "destination", "recording", "workingDirectory",
                        "executable", "root").contains(field.getKey())) addPath(field.getValue(), paths);
                if (field.getValue().isContainerNode()) collectPaths(field.getValue(), paths);
            }
        } else if (value.isArray()) {
            for (var entry : value) collectPaths(entry, paths);
        }
    }

    private static void addPath(JsonNode value, Set<String> paths) {
        if (!value.isTextual()) return;
        try {
            if (Path.of(value.textValue()).isAbsolute()) paths.add(value.textValue());
        } catch (InvalidPathException invalid) {
            // The observed field may describe another kind of target, such as a URI.
        }
    }

    private static void showEffects(VBox details, JsonNode effects) {
        if (effects.isEmpty()) return;
        details.getChildren().add(OutcomeView.section("Reported effects",
                OutcomeView.table(OutcomeView.rows(effects), OutcomeView.field("At", "at"),
                        OutcomeView.field("Effect", "description"))));
    }

    private static void showLogs(VBox details, JsonNode logs) {
        if (logs.isEmpty()) return;
        var table = OutcomeView.table(OutcomeView.rows(logs), OutcomeView.field("At", "at"),
                OutcomeView.field("Level", "level"), OutcomeView.field("Logger", "logger"),
                OutcomeView.field("Message", "message"));
        var entry = OutcomeView.group();
        table.getSelectionModel().selectedItemProperty().addListener((observable, old, selected) -> {
            entry.getChildren().clear();
            if (selected == null) return;
            entry.getChildren().add(OutcomeView.value(selected.path("message")));
            if (selected.hasNonNull("exception")) {
                entry.getChildren().add(OutcomeView.value(selected.path("exception").path("stackTrace")));
            }
        });
        details.getChildren().add(OutcomeView.section("Deliberate Routine logs", OutcomeView.group(table, entry)));
    }

    static void configureTree(TreeTableView<JsonNode> table) {
        table.setShowRoot(false);
        table.setFixedCellSize(26);
        table.setColumnResizePolicy(TreeTableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("No recorded call entries"));
        var name = new TreeTableColumn<JsonNode, String>("Call");
        name.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().getValue().path("name")
                .asText(row.getValue().getValue().path("operationId").asText())));
        name.setSortable(false);
        var state = new TreeTableColumn<JsonNode, String>("State");
        state.setCellValueFactory(row -> new ReadOnlyStringWrapper(OutcomeView.state(row.getValue().getValue()
                .path("state").asText())));
        state.setSortable(false);
        var duration = new TreeTableColumn<JsonNode, String>("Body duration");
        duration.setCellValueFactory(row -> new ReadOnlyStringWrapper(OutcomeView.elapsed(row.getValue().getValue())));
        duration.setSortable(false);
        table.getColumns().setAll(java.util.List.of(name, state, duration));
    }

    static TreeItem<JsonNode> buildTree(java.util.List<JsonNode> calls, LinkedHashMap<String, TreeItem<JsonNode>> items) {
        var root = new TreeItem<JsonNode>();
        root.setExpanded(true);
        for (var call : calls) items.put(id(call), new TreeItem<>(call));
        for (var item : items.values()) {
            var parent = items.get(item.getValue().path("parentCallId").asText());
            if (parent == null) parent = root;
            parent.getChildren().add(item);
            item.setExpanded(true);
        }
        return root;
    }

    private static String id(JsonNode call) {
        return call.path("callId").asText();
    }
}
