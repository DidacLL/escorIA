package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import static escoria.dashboard.ConfigurationView.JSON;
import static escoria.dashboard.ConfigurationView.field;
import static escoria.dashboard.ConfigurationView.message;
import static escoria.dashboard.ConfigurationView.shortType;
import static escoria.dashboard.ConfigurationView.text;

final class SettingsPage extends VBox {
    private final DashboardSession session;
    private final String group;
    private final Editor form;
    private final Consumer<String> changed;
    private final Consumer<JsonNode> settingLoaded;
    private final Label status = message("");
    private final Label problems = message("");
    private final TextArea values = new TextArea();
    private final Button save = new Button("Save");
    private final Button revert = new Button("Revert");
    private final Button apply = new Button("Apply (Restart core…)");
    private JsonNode response;
    private boolean dirty;
    private boolean loading;
    private boolean saving;
    private long requestVersion;

    interface Editor {
        Node node();
        void load(JsonNode saved);
        JsonNode value();
    }

    private SettingsPage(DashboardSession session, String title, String group, Runnable restart,
                         Consumer<String> changed, Consumer<JsonNode> settingLoaded,
                         Function<Runnable, Editor> editor) {
        this.session = session;
        this.group = group;
        this.changed = changed;
        this.settingLoaded = settingLoaded;
        form = editor.apply(this::changed);
        setPadding(new Insets(12));
        setSpacing(8);

        save.setOnAction(event -> save());
        revert.setOnAction(event -> {
            dirty = false;
            if (response != null) display(response);
            refresh();
        });
        apply.setOnAction(event -> restart.run());
        values.setEditable(false);
        values.setWrapText(false);
        values.setPrefRowCount(8);
        values.setAccessibleText("Saved and effective settings");
        var data = new TitledPane("Saved and effective values", values);
        data.setExpanded(false);
        problems.setStyle("-fx-text-fill: -fx-accent;");
        getChildren().addAll(message(title), form.node(), new HBox(8, save, revert, apply),
                status, problems, data);
        session.connectedProperty().addListener((observable, before, value) -> updateButtons());
        updateButtons();
    }

    static List<String> informationGroups() {
        return List.of("computerApplications", "encoder.e5", "generator.llamaCpp", "recognition.ocr.tesseract",
                "recognition.speech.vosk", "summarize.stopwords");
    }

    static SettingsPage applications(DashboardSession session, Runnable restart, Consumer<String> changed,
                                     Consumer<JsonNode> loaded) {
        return new SettingsPage(session, "Configured applications", "computerApplications", restart,
                changed, loaded, ConfiguredApplications::new);
    }

    static SettingsPage preferences(DashboardSession session, Runnable restart, Consumer<String> changed,
                                    Consumer<JsonNode> loaded) {
        return new SettingsPage(session, "Preferred implementations", "familyPreferences", restart,
                changed, loaded, draft -> new FamilyPreferences(session, draft));
    }

    static Map<String, SettingsPage> operations(DashboardSession session, Runnable restart, Consumer<String> changed,
                                                Consumer<JsonNode> loaded) {
        var groups = new LinkedHashMap<String, SettingsPage>();
        var pages = List.of(
                new Domain("Ranked chooser (lexical)", "choose.ranked.lexical", List.of(
                        decimal("minimum", "Minimum score (greater than 0, at most 1)", "0", "1", false),
                        decimal("lead", "Lead (greater than 0, at most 1)", "0", "1", false))),
                new Domain("Ranked chooser (E5)", "choose.ranked.e5", List.of(
                        decimal("minimum", "Minimum score (−1 to 1)", "-1", "1", true),
                        decimal("lead", "Lead (greater than 0, at most 2)", "0", "2", false))),
                new Domain("Nearest-example classifier", "classify.examples.nearest", List.of(
                        decimal("minimum", "Minimum score (0 to 1)", "0", "1", true),
                        decimal("margin", "Minimum margin (0 to 1)", "0", "1", true))),
                new Domain("Naive Bayes classifier", "classify.nb", List.of(
                        decimal("minimumLogLead", "Minimum log lead (0 or greater)", "0", null, true))),
                new Domain("E5 encoder", "encoder.e5", List.of(
                        spec("enabled", "Enabled", Kind.BOOLEAN),
                        spec("modelDirectory", "Model directory", Kind.DIRECTORY),
                        spec("threads", "Intra-op threads", Kind.POSITIVE_INTEGER))),
                new Domain("Local generator (llama.cpp)", "generator.llamaCpp", List.of(
                        spec("enabled", "Enabled", Kind.BOOLEAN),
                        spec("executablePath", "llama-server executable", Kind.FILE),
                        spec("modelPath", "Model file", Kind.FILE),
                        spec("port", "Port (0 for automatic)", Kind.PORT),
                        spec("contextSize", "Context size", Kind.POSITIVE_INTEGER),
                        spec("threads", "Threads", Kind.POSITIVE_INTEGER),
                        spec("maxTokens", "Token cap", Kind.POSITIVE_INTEGER),
                        spec("startupTimeoutSeconds", "Startup timeout (seconds)", Kind.POSITIVE_INTEGER),
                        spec("queueTimeoutSeconds", "Queue timeout (seconds)", Kind.POSITIVE_INTEGER),
                        spec("requestTimeoutSeconds", "Request timeout (seconds)", Kind.POSITIVE_INTEGER))),
                new Domain("OCR (Tesseract)", "recognition.ocr.tesseract", List.of(
                        spec("traineddataDirectory", "Traineddata directory", Kind.DIRECTORY),
                        spec("languages", "Language tags → traineddata names (JSON object)", Kind.MAP))),
                new Domain("Recorded speech (Vosk)", "recognition.speech.vosk", List.of(
                        spec("models", "Language tags → model directories (JSON object)", Kind.MAP))),
                new Domain("Extractive summary", "summarize.stopwords", List.of(
                        spec("filesByLanguage", "Language tags → stopword files (JSON object)", Kind.MAP))));
        for (Domain domain : pages) {
            groups.put(domain.title(), new SettingsPage(session, domain.title(), domain.group(), restart,
                    changed, loaded, draft -> new DomainFields(domain, draft)));
        }
        return groups;
    }

    void refresh() {
        if (!session.connectedProperty().get() || loading || saving) return;
        loading = true;
        long version = ++requestVersion;
        updateButtons();
        session.request("settings.get", JSON.createObjectNode().put("group", group), result -> {
            if (version != requestVersion) return;
            loading = false;
            display(result);
        }, error -> {
            if (version != requestVersion) return;
            loading = false;
            updateButtons();
            status.setText(error);
        });
    }

    boolean isDirty() {
        return dirty;
    }

    private void changed() {
        dirty = true;
        updateButtons();
    }

    private void display(JsonNode result) {
        response = result;
        settingLoaded.accept(result);
        if (!dirty) form.load(result.path("saved"));
        var details = new ArrayList<String>();
        result.path("problems").forEach(problem -> details.add(problem.asText()));
        problems.setText(String.join("\n", details));
        values.setText("Saved\n" + result.path("saved").toPrettyString()
                + "\n\nEffective\n" + result.path("effective").toPrettyString());
        JsonNode effective = result.path("effective");
        boolean unconfigured = effective.isNull() || (rankedChoice(group)
                && effective.path("minimum").isNull() && effective.path("lead").isNull());
        String state = result.path("restartRequired").asBoolean() ? "Saved changes require restart."
                : unconfigured ? "Unconfigured." : "";
        status.setText((dirty ? "Unsaved edits. " : "") + state);
        updateButtons();
    }

    private void save() {
        if (saving || response == null) return;
        JsonNode value;
        try {
            value = form.value();
        } catch (IllegalArgumentException error) {
            status.setText(error.getMessage());
            return;
        }
        saving = true;
        updateButtons();
        ObjectNode params = JSON.createObjectNode().put("group", group).set("value", value);
        session.request("settings.save", params, result -> {
            saving = false;
            boolean reportedProblems = result.path("problems").size() > 0;
            dirty = reportedProblems;
            display(result);
            if (reportedProblems) {
                status.setText("The core reported settings problems. Review the saved and effective values.");
            } else {
                status.setText(result.path("restartRequired").asBoolean()
                        ? "Saved. Restart the core to apply." : "Settings saved.");
            }
            changed.accept(status.getText());
        }, error -> {
            saving = false;
            updateButtons();
            status.setText(error);
        });
    }

    private void updateButtons() {
        boolean connected = session.connectedProperty().get();
        form.node().setDisable(response == null || saving);
        save.setDisable(!connected || response == null || !dirty || saving || loading);
        revert.setDisable(!dirty || saving);
        apply.setDisable(!connected || saving || response == null || !response.path("restartRequired").asBoolean());
    }

    private static final class FamilyPreferences extends GridPane implements Editor {
        private record Choice(String id, String label) {}
        private final DashboardSession session;
        private final Runnable changed;
        private final Map<String, ComboBox<Choice>> controls = new LinkedHashMap<>();
        private final Map<String, Choice> initial = new LinkedHashMap<>();
        private ObjectNode original = JSON.createObjectNode();

        FamilyPreferences(DashboardSession session, Runnable changed) {
            this.session = session;
            this.changed = changed;
            setHgap(8);
            setVgap(8);
        }

        @Override public Node node() { return this; }

        @Override
        public void load(JsonNode saved) {
            getChildren().clear();
            controls.clear();
            initial.clear();
            original = saved instanceof ObjectNode object ? object.deepCopy() : JSON.createObjectNode();
            List<JsonNode> families = new ArrayList<>();
            session.catalog().path("families").forEach(families::add);
            families.sort(java.util.Comparator.comparing(entry -> shortType(text(entry, "family"))));
            int row = 0;
            for (JsonNode family : families) {
                String name = text(family, "family");
                var control = new ComboBox<Choice>();
                control.setMaxWidth(Double.MAX_VALUE);
                var none = new Choice(null, "No preference");
                control.getItems().add(none);
                for (JsonNode id : family.path("availableIds")) {
                    control.getItems().add(option(id.asText(), false));
                }
                JsonNode raw = saved.path(name);
                String id = raw.isTextual() ? raw.textValue() : null;
                Choice selected = id == null ? none : control.getItems().stream()
                        .filter(option -> id.equals(option.id())).findFirst().orElseGet(() -> {
                            Choice unavailable = option(id, true);
                            control.getItems().add(unavailable);
                            return unavailable;
                        });
                if (!raw.isMissingNode() && !raw.isNull() && id == null) {
                    selected = new Choice(null, "Invalid saved choice: " + raw);
                    control.getItems().add(selected);
                }
                initial.put(name, selected);
                control.setConverter(new StringConverter<>() {
                    @Override public String toString(Choice value) { return value == null ? "" : value.label(); }
                    @Override public Choice fromString(String value) { return null; }
                });
                control.setValue(selected);
                control.valueProperty().addListener((observable, before, choice) -> changed.run());
                controls.put(name, control);
                field(this, row++, shortType(name), control);
            }
        }

        private Choice option(String id, boolean unavailable) {
            for (JsonNode operation : session.catalog().path("operations")) {
                if (id.equals(text(operation, "operationId"))) {
                    String label = text(operation, "name") + " (" + id + ")";
                    if (unavailable) {
                        String reason = text(operation, "reason");
                        label += reason.isEmpty() ? " — Unavailable for this family" : " — " + reason;
                    }
                    return new Choice(id, label);
                }
            }
            return new Choice(id, unavailable ? id + " — Unavailable" : id);
        }

        @Override
        public JsonNode value() {
            ObjectNode draft = original.deepCopy();
            controls.forEach((family, control) -> {
                Choice choice = control.getValue();
                if (java.util.Objects.equals(choice, initial.get(family))) return;
                if (choice != null && choice.id() != null) draft.put(family, choice.id());
                else if (draft.has(family)) draft.putNull(family);
            });
            return draft;
        }
    }

    private static boolean rankedChoice(String group) {
        return group.equals("choose.ranked.lexical") || group.equals("choose.ranked.e5");
    }

    private enum Kind { BOOLEAN, FILE, DIRECTORY, POSITIVE_INTEGER, PORT, DECIMAL, MAP }

    private record Spec(String key, String label, Kind kind, BigDecimal minimum, BigDecimal maximum,
                        boolean includeMinimum) {}
    private record Domain(String title, String group, List<Spec> fields) {}

    private static Spec spec(String key, String label, Kind kind) {
        return new Spec(key, label, kind, null, null, true);
    }

    private static Spec decimal(String key, String label, String minimum, String maximum, boolean includeMinimum) {
        return new Spec(key, label, Kind.DECIMAL, new BigDecimal(minimum),
                maximum == null ? null : new BigDecimal(maximum), includeMinimum);
    }

    private static final class DomainFields extends GridPane implements Editor {
        private final Domain domain;
        private final Runnable changed;
        private final Map<Spec, javafx.scene.control.Control> controls = new LinkedHashMap<>();
        private boolean loading;

        DomainFields(Domain domain, Runnable changed) {
            this.domain = domain;
            this.changed = changed;
            setHgap(8);
            setVgap(8);
            int row = 0;
            for (Spec spec : domain.fields()) {
                var control = control(spec);
                controls.put(spec, control);
                Node view = control;
                if (spec.kind() == Kind.FILE || spec.kind() == Kind.DIRECTORY) {
                    var path = (TextField) control;
                    var pick = new Button("Browse…");
                    pick.setOnAction(event -> {
                        var window = getScene().getWindow();
                        var file = spec.kind() == Kind.DIRECTORY ? new DirectoryChooser().showDialog(window)
                                : new FileChooser().showOpenDialog(window);
                        if (file != null) path.setText(file.getAbsolutePath());
                    });
                    view = new HBox(6, path, pick);
                    HBox.setHgrow(path, Priority.ALWAYS);
                }
                field(this, row++, spec.label(), view);
            }
        }

        private javafx.scene.control.Control control(Spec spec) {
            if (spec.kind() == Kind.BOOLEAN) {
                var check = new CheckBox();
                check.selectedProperty().addListener((observable, before, after) -> changed());
                return check;
            }
            if (spec.kind() == Kind.MAP) {
                var map = new TextArea();
                map.setPrefRowCount(4);
                map.textProperty().addListener((observable, before, after) -> changed());
                return map;
            }
            var input = new TextField();
            input.textProperty().addListener((observable, before, after) -> changed());
            return input;
        }

        private void changed() {
            if (!loading) changed.run();
        }

        @Override public Node node() { return this; }

        @Override
        public void load(JsonNode saved) {
            loading = true;
            controls.forEach((spec, control) -> {
                JsonNode value = saved.path(spec.key());
                if (control instanceof CheckBox check) check.setSelected(value.asBoolean(false));
                else if (control instanceof TextArea map) map.setText(value.isMissingNode() || value.isNull()
                        ? "" : value.toPrettyString());
                else ((TextField) control).setText(value.isMissingNode() || value.isNull()
                            ? "" : value.asText());
            });
            loading = false;
        }

        @Override
        public JsonNode value() {
            ObjectNode draft = JSON.createObjectNode();
            controls.forEach((spec, control) -> {
                if (control instanceof CheckBox check) {
                    draft.put(spec.key(), check.isSelected());
                    return;
                }
                var field = (javafx.scene.control.TextInputControl) control;
                String input = field.getText();
                if (input.isBlank()) {
                    switch (spec.kind()) {
                        case FILE, DIRECTORY -> draft.putNull(spec.key());
                        case MAP -> draft.putObject(spec.key());
                        case DECIMAL -> {
                            if (!rankedChoice(domain.group())) throw missing(spec);
                            draft.putNull(spec.key());
                        }
                        default -> throw missing(spec);
                    }
                    return;
                }
                try {
                    switch (spec.kind()) {
                        case FILE, DIRECTORY -> draft.put(spec.key(), input);
                        case POSITIVE_INTEGER, PORT -> {
                            int number = Integer.parseInt(input.strip());
                            if (spec.kind() == Kind.PORT && (number < 0 || number > 65535)) {
                                throw new IllegalArgumentException(spec.label() + " must be between 0 and 65535.");
                            }
                            if (spec.kind() == Kind.POSITIVE_INTEGER && number < 1) {
                                throw new IllegalArgumentException(spec.label() + " must be positive.");
                            }
                            draft.put(spec.key(), number);
                        }
                        case DECIMAL -> {
                            var number = new BigDecimal(input.strip());
                            int minimum = number.compareTo(spec.minimum());
                            if (minimum < 0 || (minimum == 0 && !spec.includeMinimum())
                                    || (spec.maximum() != null && number.compareTo(spec.maximum()) > 0)) {
                                throw new IllegalArgumentException(spec.label() + " is outside its allowed range.");
                            }
                            draft.put(spec.key(), number);
                        }
                        case MAP -> {
                            JsonNode map = JSON.readTree(input);
                            if (!map.isObject() || !map.valueStream().allMatch(JsonNode::isTextual)) {
                                throw new IllegalArgumentException(spec.label() + " requires a JSON object with string values.");
                            }
                            draft.set(spec.key(), map);
                        }
                        case BOOLEAN -> throw new IllegalStateException("Expected a checkbox");
                    }
                } catch (NumberFormatException | IOException error) {
                    throw new IllegalArgumentException("Invalid value for " + spec.label() + ".", error);
                }
            });
            if (rankedChoice(domain.group())
                    && draft.hasNonNull("minimum") != draft.hasNonNull("lead")) {
                throw new IllegalArgumentException("Enter both the minimum score and lead, or leave both blank.");
            }
            return draft;
        }

        private static IllegalArgumentException missing(Spec spec) {
            return new IllegalArgumentException("Enter a value for " + spec.label() + ".");
        }
    }
}
