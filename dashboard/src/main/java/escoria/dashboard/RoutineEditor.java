package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static escoria.dashboard.ConfigurationView.JSON;
import static escoria.dashboard.ConfigurationView.field;
import static escoria.dashboard.ConfigurationView.message;
import static escoria.dashboard.ConfigurationView.shortType;
import static escoria.dashboard.ConfigurationView.text;

final class RoutineEditor extends BorderPane {
    private static final String STANDALONE = "(Standalone)";
    private static final String NEW = "";
    private static final List<String> API = CallableReference.types();

    private record Source(String name, String family, String input, String output, String body) {}
    private record Draft(Source fields, Source original, String exactBody) {}

    private final DashboardSession session;
    private final Consumer<String> openCallable;
    private final Consumer<String> changed;
    private final Map<String, Draft> drafts = new LinkedHashMap<>();
    private final Map<String, JsonNode> saved = new LinkedHashMap<>();
    private final ListView<String> routines = new ListView<>();
    private final TextField name = new TextField();
    private final ComboBox<String> family = new ComboBox<>();
    private final ComboBox<String> input = new ComboBox<>();
    private final ComboBox<String> output = new ComboBox<>();
    private final TextArea body = new TextArea();
    private final TextArea prefix = readOnlyCode();
    private final TextArea suffix = readOnlyCode();
    private final Label signature = message("");
    private final Label state = message("");
    private final Label status = message("");
    private final Label idLabel = message("");
    private final VBox diagnostics = new VBox(4);
    private final Button create = new Button("New Routine");
    private final Button save = new Button("Save");
    private final Button revert = new Button("Revert");
    private final Button apply = new Button("Apply (Restart core…)");
    private final Button run = new Button("Run");
    private final VBox editor = new VBox(8);
    private final TextField referenceSearch = new TextField();
    private final ListView<String> references = new ListView<>();
    private final TextArea referenceDetail = readOnlyCode();
    private final Map<String, String> referenceEntries = new LinkedHashMap<>();

    private String current;
    private Source original;
    private String exactBody;
    private boolean loading;
    private boolean saving;
    private boolean updating;
    private long loadVersion;
    private long listVersion;

    RoutineEditor(DashboardSession session, Runnable restart, Consumer<String> openCallable, Consumer<String> changed) {
        this.session = session;
        this.openCallable = openCallable;
        this.changed = changed;
        create.setOnAction(event -> select(NEW));
        routines.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(String id, boolean empty) {
                super.updateItem(id, empty);
                setText(empty || id == null ? null : rowLabel(id));
            }
        });
        routines.getSelectionModel().selectedItemProperty().addListener((observable, before, selected) -> {
            if (!updating && selected != null) select(selected);
        });
        VBox list = new VBox(8, create, routines);
        list.setPadding(new Insets(8));
        VBox.setVgrow(routines, Priority.ALWAYS);

        var fields = new GridPane();
        fields.setHgap(8);
        fields.setVgap(6);
        field(fields, 0, "Display name", name);
        field(fields, 1, "Routine ID", idLabel);
        field(fields, 2, "Family", family);
        field(fields, 3, "Input type", input);
        field(fields, 4, "Output type", output);
        input.setEditable(true);
        output.setEditable(true);
        input.getItems().setAll(API);
        output.getItems().setAll(API);
        input.setMaxWidth(Double.MAX_VALUE);
        output.setMaxWidth(Double.MAX_VALUE);
        family.setMaxWidth(Double.MAX_VALUE);
        body.setWrapText(false);
        body.setStyle("-fx-font-family: monospace;");
        body.setPromptText("Java execute method body");
        body.setAccessibleText("Java execute method body");
        body.setPrefRowCount(16);
        signature.setStyle("-fx-font-family: monospace;");
        prefix.setPrefRowCount(8);
        suffix.setPrefRowCount(2);
        var wrapper = new TitledPane("Generated imports and wrapper", new VBox(6, prefix, suffix));
        wrapper.setExpanded(false);

        save.setOnAction(event -> save());
        revert.setOnAction(event -> {
            if (current != null) {
                drafts.remove(current);
                open(current);
            }
        });
        apply.setOnAction(event -> restart.run());
        run.setOnAction(event -> openCallable.accept(current));
        var buttons = new HBox(8, save, revert, apply, run);
        editor.getChildren().setAll(fields, wrapper, state, signature, body, new Label("}"), diagnostics, buttons, status);
        editor.setPadding(new Insets(8));
        VBox.setVgrow(body, Priority.ALWAYS);
        var editorScroll = new ScrollPane(editor);
        editorScroll.setFitToWidth(true);
        editorScroll.setFitToHeight(true);
        editor.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.isShortcutDown() && event.getCode() == KeyCode.S && !save.isDisabled()) {
                event.consume();
                save();
            }
        });

        referenceSearch.setPromptText("Search callable reference");
        referenceSearch.textProperty().addListener((observable, before, value) -> filterReferences());
        references.getSelectionModel().selectedItemProperty().addListener((observable, before, value) ->
                referenceDetail.setText(value == null ? "" : referenceEntries.get(value)));
        referenceDetail.setWrapText(true);
        referenceDetail.setPrefRowCount(8);
        VBox reference = new VBox(8, new Label("Callable reference"), referenceSearch, references, referenceDetail);
        reference.setPadding(new Insets(8));
        VBox.setVgrow(references, Priority.ALWAYS);

        var panes = new SplitPane(list, editorScroll, reference);
        panes.setDividerPositions(0.20, 0.80);
        setCenter(panes);

        family.valueProperty().addListener((observable, before, value) -> updateDraft());
        name.textProperty().addListener((observable, before, value) -> updateDraft());
        input.getEditor().textProperty().addListener((observable, before, value) -> updateDraft());
        output.getEditor().textProperty().addListener((observable, before, value) -> updateDraft());
        body.textProperty().addListener((observable, before, value) -> updateDraft());
        session.connectedProperty().addListener((observable, before, value) -> updateButtons());

        refreshReference();
        updateButtons();
    }

    boolean hasUnsavedChanges() {
        return !drafts.isEmpty();
    }

    void refresh() {
        refreshReference();
        if (!session.connectedProperty().get()) return;
        long version = ++listVersion;
        session.request("routine.list", JSON.createObjectNode(), result -> {
            if (version != listVersion) return;
            saved.clear();
            result.path("routines").forEach(row -> saved.put(text(row, "routineId"), row));
            refreshRows();
            if (current != null && !current.isEmpty() && !drafts.containsKey(current) && !saving && !loading) {
                open(current);
            }
        }, error -> {
            if (version == listVersion) status.setText(error);
        });
    }

    private void select(String id) {
        if (id.equals(current)) {
            if (!loading && original == null) open(id);
            return;
        }
        open(id);
    }

    private void open(String id) {
        current = id;
        original = null;
        exactBody = "";
        long version = ++loadVersion;
        status.setText("");
        refreshRows();
        if (id.isEmpty()) {
            showDraft(id, drafts.get(id), new Source("", STANDALONE, "", "", ""), "", null);
        } else if (drafts.containsKey(id)) {
            Draft draft = drafts.get(id);
            showDraft(id, draft, draft.original(), draft.exactBody(), saved.get(id));
        } else {
            loading = true;
            updateButtons();
            session.request("routine.get", JSON.createObjectNode().put("routineId", id), result -> {
                if (version != loadVersion) return;
                saved.put(id, result);
                JsonNode declaration = result.path("declaration");
                String source = result.path("body").asText("");
                showDraft(id, null, new Source(text(result, "displayName"),
                                declaration.path("family").asText(STANDALONE),
                                text(declaration, "inputType"), text(declaration, "outputType"), source),
                        source, result);
            }, error -> {
                if (version != loadVersion) return;
                loading = false;
                status.setText(error);
                updateButtons();
            });
        }
    }

    private void showDraft(String id, Draft draft, Source baseline, String source, JsonNode stored) {
        updating = true;
        loading = false;
        idLabel.setText(id.isEmpty() ? "Assigned on first save" : id);
        // Read back the JavaFX representation while retaining the exact original for an untouched body.
        body.setText(baseline.body());
        original = new Source(baseline.name(), baseline.family(), baseline.input(), baseline.output(), body.getText());
        exactBody = source;
        Source fields = draft == null ? original : draft.fields();
        name.setText(fields.name());
        if (!family.getItems().contains(fields.family())) family.getItems().add(fields.family());
        family.setValue(fields.family());
        setType(input, fields.input());
        setType(output, fields.output());
        body.setText(fields.body());
        JsonNode wrapper = stored == null ? JSON.missingNode() : stored.path("wrapper");
        prefix.setText(text(wrapper, "prefix"));
        suffix.setText(text(wrapper, "suffix"));
        updating = false;
        updateDraft();
        refreshRows();
    }

    private static void setType(ComboBox<String> control, String value) {
        control.setValue(value);
        control.getEditor().setText(value);
    }

    private Source fields() {
        return new Source(name.getText(), family.getValue() == null ? STANDALONE : family.getValue(),
                input.getEditor().getText(), output.getEditor().getText(), body.getText());
    }

    private void updateDraft() {
        if (updating || current == null || original == null) return;
        Source value = fields();
        if (value.equals(original)) drafts.remove(current);
        else drafts.put(current, new Draft(value, original, exactBody));
        boolean standalone = STANDALONE.equals(value.family());
        input.setDisable(!standalone);
        output.setDisable(!standalone);
        signature.setText("protected " + declaredType(value, "outputType") + " execute("
                + declaredType(value, "inputType") + " input) throws Exception {");
        refreshStatus();
        routines.refresh();
        updateButtons();
    }

    private String declaredType(Source value, String field) {
        if (STANDALONE.equals(value.family())) return field.equals("inputType") ? value.input() : value.output();
        for (JsonNode candidate : session.catalog().path("families")) {
            if (value.family().equals(text(candidate, "family"))) return shortType(text(candidate, field));
        }
        return "?";
    }

    private void updateButtons() {
        boolean connected = session.connectedProperty().get();
        boolean selected = current != null && original != null && !loading;
        editor.setDisable(!selected && (current == null || loading));
        name.setDisable(!selected || saving);
        family.setDisable(!selected || saving);
        boolean standalone = STANDALONE.equals(family.getValue());
        input.setDisable(!selected || saving || !standalone);
        output.setDisable(!selected || saving || !standalone);
        body.setDisable(!selected || saving);
        save.setDisable(!connected || !selected || saving || !drafts.containsKey(current));
        revert.setDisable(!selected || saving || !drafts.containsKey(current));
        JsonNode row = saved.get(current);
        run.setDisable(!connected || row == null || !row.path("loaded").asBoolean());
        apply.setDisable(!connected || row == null || !row.path("restartRequired").asBoolean());
        routines.setDisable(saving);
        create.setDisable(!connected || saving);
    }

    private String rowLabel(String id) {
        JsonNode row = saved.get(id);
        String display = id.isEmpty() ? "New Routine" : text(row, "displayName");
        Draft draft = drafts.get(id);
        if (draft != null && !draft.fields().name().isBlank()) display = draft.fields().name();
        if (display.isBlank()) display = id;
        var label = new StringBuilder(display);
        if (!id.isEmpty()) {
            JsonNode declaration = row == null ? JSON.missingNode() : row.path("declaration");
            String type = declaration.has("family") ? shortType(text(declaration, "family"))
                    : shortType(text(declaration, "inputType")) + " → " + shortType(text(declaration, "outputType"));
            label.append('\n').append(id).append('\n').append(type).append(" · ")
                    .append(row != null && row.path("loaded").asBoolean() ? "Installed" : "Not installed");
            if (row != null && !row.path("diagnostics").isEmpty()) label.append(" · Diagnostics");
        }
        if (draft != null) label.append(" · Unsaved edits");
        return label.toString();
    }

    private void refreshRows() {
        var ids = new ArrayList<>(saved.keySet());
        ids.sort(Comparator.comparing(id -> text(saved.get(id), "displayName"), String.CASE_INSENSITIVE_ORDER));
        for (String id : drafts.keySet()) if (!ids.contains(id) && !id.isEmpty()) ids.add(id);
        if (NEW.equals(current) || drafts.containsKey(NEW)) ids.addFirst(NEW);
        updating = true;
        if (!routines.getItems().equals(ids)) routines.getItems().setAll(ids);
        routines.getSelectionModel().select(current);
        updating = false;
        routines.refresh();
    }

    private void refreshStatus() {
        JsonNode row = saved.get(current);
        if (row == null) {
            state.setText("Unsaved definition");
            diagnostics.getChildren().clear();
            return;
        }
        String text = row.path("loaded").asBoolean() ? "Installed at core startup" : "Not installed";
        if (row.path("restartRequired").asBoolean()) text += " · Saved changes require restart";
        if (drafts.containsKey(current)) text += " · Unsaved edits";
        state.setText(text);
        // The core reports locations for the startup source. Avoid jumping into a different draft.
        boolean matchingSource = !row.path("restartRequired").asBoolean() && body.getText().equals(original.body());
        diagnostics.getChildren().clear();
        for (JsonNode diagnostic : row.path("diagnostics")) {
            String location = diagnostic.has("line")
                    ? " (line " + diagnostic.path("line").asLong() + ", column " + diagnostic.path("column").asLong() + ")" : "";
            var detail = message(text(diagnostic, "kind") + location + " — " + text(diagnostic, "message"));
            diagnostics.getChildren().add(detail);
            if (diagnostic.has("offset") && matchingSource) {
                int offset = diagnostic.path("offset").asInt(-1);
                int normalized = editorOffset(exactBody, body.getText(), offset);
                if (normalized >= 0) {
                    var locate = new Button("Go to location");
                    locate.setOnAction(event -> {
                        body.requestFocus();
                        body.positionCaret(normalized);
                    });
                    diagnostics.getChildren().add(locate);
                }
            }
        }
    }

    static int editorOffset(String source, String displayed, int offset) {
        if (offset < 0 || offset > source.length()) return -1;
        if (displayed.equals(source)) return offset;
        if (!displayed.equals(source.replace("\r\n", "\n"))) return -1;
        int removed = 0;
        for (int i = 0; i < offset && i + 1 < source.length(); i++) {
            if (source.charAt(i) == '\r' && source.charAt(i + 1) == '\n') removed++;
        }
        return offset - removed;
    }

    private void save() {
        if (original == null) return;
        Source value = fields();
        if (value.name().isBlank() || (STANDALONE.equals(value.family())
                && (value.input().isBlank() || value.output().isBlank()))) {
            status.setText("Enter a display name and declare a family or both Java types.");
            return;
        }
        boolean bodyChanged = !value.body().equals(original.body());
        if (bodyChanged && !exactBody.equals(original.body())) {
            var dialog = new Alert(Alert.AlertType.CONFIRMATION,
                    "The saved body contains line endings or characters the editor changes. Save the edited text as shown?",
                    ButtonType.OK, ButtonType.CANCEL);
            dialog.initOwner(getScene().getWindow());
            if (dialog.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        }
        String id = current;
        ObjectNode params = JSON.createObjectNode().put("displayName", value.name())
                .put("body", bodyChanged ? value.body() : exactBody);
        if (!id.isEmpty()) params.put("routineId", id);
        ObjectNode declaration = params.putObject("declaration");
        if (STANDALONE.equals(value.family())) declaration.put("inputType", value.input()).put("outputType", value.output());
        else declaration.put("family", value.family());
        saving = true;
        updateButtons();
        session.request("routine.save", params, result -> {
            drafts.remove(id);
            saving = false;
            open(result.path("routineId").asText());
            refresh();
            changed.accept("Routine saved. Restart the core to apply the definition.");
        }, error -> {
            saving = false;
            status.setText(error);
            updateButtons();
        });
    }

    private void refreshReference() {
        String familySelection = family.getValue();
        List<String> familyOptions = new ArrayList<>(List.of(STANDALONE));
        session.catalog().path("families").forEach(row -> familyOptions.add(text(row, "family")));
        if (familySelection != null && !familyOptions.contains(familySelection)) familyOptions.add(familySelection);
        if (!family.getItems().equals(familyOptions)) {
            updating = true;
            family.getItems().setAll(familyOptions);
            family.setValue(familySelection == null ? STANDALONE : familySelection);
            updating = false;
        }
        referenceEntries.clear();
        for (JsonNode row : session.catalog().path("operations")) {
            referenceEntries.put(text(row, "operationId"), text(row, "description") + "\n"
                    + text(row, "inputType") + " → " + text(row, "outputType") + "\n"
                    + text(row, "family") + (row.path("available").asBoolean() ? "" : "\n" + text(row, "reason")));
        }
        for (String type : API) referenceEntries.putIfAbsent(type, CallableReference.describe(type));
        referenceEntries.put("Runtime bindings", """
                operations().require(id, Family.class)
                operations().require(id, Input.class, Output.class)
                operations().preferred(Family.class)
                reportEffect(description)
                """);
        filterReferences();
    }

    private void filterReferences() {
        String selected = references.getSelectionModel().getSelectedItem();
        String query = referenceSearch.getText().toLowerCase(java.util.Locale.ROOT);
        references.getItems().setAll(referenceEntries.keySet().stream()
                .filter(key -> (key + "\n" + referenceEntries.get(key)).toLowerCase(java.util.Locale.ROOT)
                        .contains(query))
                .toList());
        if (references.getItems().contains(selected)) references.getSelectionModel().select(selected);
    }

    private static TextArea readOnlyCode() {
        var field = new TextArea();
        field.setEditable(false);
        field.setWrapText(false);
        field.setStyle("-fx-font-family: monospace;");
        return field;
    }
}
