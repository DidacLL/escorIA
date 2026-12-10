package escoria.dashboard;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

final class ConfigurationView extends BorderPane {
    static final ObjectMapper JSON = new ObjectMapper().enable(
            DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
            DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    private static final String INFORMATION = "Information";
    private static final String APPLICATIONS = "Configured applications";
    private static final String PREFERENCES = "Preferred implementations";
    private static final String OPERATION_SETTINGS = "Operation settings";
    private static final String ROUTINES = "Routines";

    private final DashboardSession session;
    private final ListView<String> navigation = new ListView<>();
    private final BorderPane page = new BorderPane();
    private final TextField search = new TextField();
    private final RoutineEditor routines;
    private final InformationView information;
    private final SettingsPage applications;
    private final SettingsPage preferences;
    private final Map<String, SettingsPage> settings;
    private final ListView<String> groups = new ListView<>();
    private final BorderPane settingPage = new BorderPane();
    private final SplitPane operationSettings;
    private final Map<String, JsonNode> effectiveSettings = new LinkedHashMap<>();
    private final Map<String, JsonNode> savedSettings = new LinkedHashMap<>();
    private String selected = INFORMATION;
    private boolean settingsScanned;

    ConfigurationView(DashboardSession session, DashboardPreferences preferences, Runnable restart,
                      Consumer<String> openCallable, Consumer<String> changed) {
        this.session = session;
        information = new InformationView(session, preferences, openCallable);
        routines = new RoutineEditor(session, restart, openCallable, changed);
        Consumer<JsonNode> settingLoaded = this::setInformationPaths;
        applications = SettingsPage.applications(session, restart, changed, settingLoaded);
        this.preferences = SettingsPage.preferences(session, restart, changed, settingLoaded);
        settings = SettingsPage.operations(session, restart, changed, settingLoaded);

        search.setPromptText("Find a configuration section");
        search.textProperty().addListener((observable, before, value) -> updateNavigation());
        navigation.getSelectionModel().selectedItemProperty().addListener((observable, before, value) -> {
            if (value != null) display(value);
        });
        VBox sections = new VBox(8, search, navigation);
        sections.setPadding(new Insets(8));
        VBox.setVgrow(navigation, Priority.ALWAYS);
        var layout = new SplitPane(sections, page);
        layout.setDividerPositions(0.20);
        setCenter(layout);

        groups.getItems().setAll(settings.keySet());
        groups.setPrefWidth(200);
        groups.getSelectionModel().selectedItemProperty().addListener((observable, before, value) -> {
            if (value != null) {
                var group = settings.get(value);
                settingPage.setCenter(scroll(group));
                group.refresh();
            }
        });
        operationSettings = new SplitPane(groups, settingPage);
        operationSettings.setDividerPositions(0.25);

        session.connectedProperty().addListener((observable, before, value) -> {
            if (!value) settingsScanned = false;
        });
        updateNavigation();
        display(INFORMATION);
    }

    private void setInformationPaths(JsonNode response) {
        String name = text(response, "group");
        effectiveSettings.put(name, response.path("effective"));
        savedSettings.put(name, response.path("saved"));
        information.includeSettings(effectiveSettings.values(), savedSettings.values());
    }

    boolean hasUnsavedChanges() {
        return routines.hasUnsavedChanges() || applications.isDirty() || preferences.isDirty()
                || settings.values().stream().anyMatch(SettingsPage::isDirty);
    }

    void refresh() {
        if (ROUTINES.equals(selected)) routines.refresh();
        if (PREFERENCES.equals(selected)) preferences.refresh();
        if (APPLICATIONS.equals(selected)) applications.refresh();
        if (INFORMATION.equals(selected)) {
            information.refresh();
            if (session.connectedProperty().get() && !settingsScanned) {
                settingsScanned = true;
                for (String group : SettingsPage.informationGroups()) {
                    session.request("settings.get", JSON.createObjectNode().put("group", group), result -> {
                        setInformationPaths(result);
                    }, ignored -> {});
                }
            }
        }
        if (OPERATION_SETTINGS.equals(selected)) {
            var group = settings.get(groups.getSelectionModel().getSelectedItem());
            if (group != null) group.refresh();
        }
    }

    void showInformation(String path) {
        show(INFORMATION);
        if (path != null && !path.isBlank()) information.bookmark(path);
    }

    void showRoutines() {
        show(ROUTINES);
    }

    void showPreferences() {
        show(PREFERENCES);
    }

    void showOperationSettings(String operationId) {
        if (operationId.startsWith("computer.apps.")) {
            show(APPLICATIONS);
            return;
        }
        show(OPERATION_SETTINGS);
        String group = switch (operationId) {
            case "choose.ranked.lexical" -> "Ranked chooser (lexical)";
            case "choose.ranked.e5" -> "Ranked chooser (E5)";
            case "classify.examples.nearest" -> "Nearest-example classifier";
            case "classify.examples.nb", "classify.nb.fit", "classify.nb.fitted" -> "Naive Bayes classifier";
            case "recognition.ocr.tesseract" -> "OCR (Tesseract)";
            case "recognition.speech.vosk" -> "Recorded speech (Vosk)";
            case "text.summarize.extractive" -> "Extractive summary";
            case "choose.criterion.generated", "judge.support.generated", "text.extract.generated",
                 "text.summarize.generated", "text.reformulate.generated" -> "Local generator (llama.cpp)";
            default -> operationId.endsWith(".e5") ? "E5 encoder" : "";
        };
        if (!group.isEmpty()) groups.getSelectionModel().select(group);
    }

    private void show(String section) {
        if (!navigation.getItems().contains(section)) search.clear();
        navigation.getSelectionModel().select(section);
        if (!section.equals(selected)) display(section);
    }

    private void updateNavigation() {
        String query = search.getText().strip().toLowerCase(Locale.ROOT);
        var matches = List.of(INFORMATION, APPLICATIONS, PREFERENCES, OPERATION_SETTINGS, ROUTINES).stream()
                .filter(name -> name.toLowerCase(Locale.ROOT).contains(query)
                        || (name.equals(OPERATION_SETTINGS) && settings.keySet().stream()
                        .anyMatch(group -> group.toLowerCase(Locale.ROOT).contains(query))))
                .toList();
        navigation.getItems().setAll(matches);
        if (matches.contains(selected)) navigation.getSelectionModel().select(selected);
    }

    private void display(String section) {
        selected = section;
        switch (section) {
            case INFORMATION -> page.setCenter(scroll(information));
            case APPLICATIONS -> page.setCenter(scroll(applications));
            case PREFERENCES -> page.setCenter(scroll(preferences));
            case ROUTINES -> page.setCenter(routines);
            case OPERATION_SETTINGS -> {
                page.setCenter(operationSettings);
                if (groups.getSelectionModel().isEmpty()) groups.getSelectionModel().selectFirst();
            }
            default -> throw new IllegalArgumentException("Unknown configuration section " + section);
        }
        refresh();
    }

    private static ScrollPane scroll(Node content) {
        var pane = new ScrollPane(content);
        pane.setFitToWidth(true);
        return pane;
    }

    static Label message(String text) {
        var label = new Label(text);
        label.setWrapText(true);
        return label;
    }

    static void field(GridPane grid, int row, String name, Node control) {
        Label label = new Label(name);
        label.setLabelFor(control);
        grid.addRow(row, label, control);
        GridPane.setHgrow(control, Priority.ALWAYS);
    }

    static String text(JsonNode object, String field) {
        return object == null ? "" : object.path(field).asText("");
    }

    static String shortType(String type) {
        return type.substring(type.lastIndexOf('.') + 1);
    }
}
