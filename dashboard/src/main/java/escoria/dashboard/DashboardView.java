package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import java.util.HashMap;
import java.util.Map;

import static escoria.dashboard.DashboardControls.text;

/** The four working destinations retain their controls and drafts while the owner navigates. */
final class DashboardView extends BorderPane {
    private enum Destination { HOME, ACTIVITY, CONFIGURATION, PLAYGROUND }

    private final DashboardSession session;
    private final HomeView home;
    private final ActivityView activity;
    private final PlaygroundView playground;
    private final ConfigurationView configuration;
    private final InspectionSelection activitySelection;
    private final InspectionSelection playgroundSelection;
    private final ToggleGroup navigation = new ToggleGroup();
    private final Map<Destination, ToggleButton> tabs = new java.util.EnumMap<>(Destination.class);
    private final Map<String, JsonNode> directInputs = new HashMap<>();
    private final Label footer = text("");
    private Destination destination;

    DashboardView(DashboardSession session, DashboardPreferences preferences) {
        this.session = session;
        var cards = new QuestionCards(session, this::inspectActivity);
        var activityInspector = new ExecutionInspector(this::addComparison, this::rerun,
                this::bookmark, cards.inspectorCards(), session.connectedProperty());
        var playgroundInspector = new ExecutionInspector(this::addComparison, this::rerun,
                this::bookmark, cards.inspectorCards(), session.connectedProperty());
        activitySelection = new InspectionSelection(activityInspector);
        playgroundSelection = new InspectionSelection(playgroundInspector);
        var everyday = new InvocationPane(session, false, this::pin, this::inspectActivity,
                this::addComparison, directInputs::put);
        var experiments = new InvocationPane(session, true, this::pin, this::inspectPlayground,
                this::addComparison, directInputs::put);
        home = new HomeView(session, preferences, everyday, cards, this::inspectActivity,
                () -> select(Destination.ACTIVITY), () -> select(Destination.CONFIGURATION),
                this::configureTarget, this::notice);
        activity = new ActivityView(session, activityInspector, cards, this::inspectActivity, this::addComparison);
        playground = new PlaygroundView(session, experiments, playgroundInspector,
                this::inspectPlayground, this::notice);
        configuration = new ConfigurationView(session, preferences, () -> confirmStop(true),
                id -> openEveryday(CallableTarget.operation(id)), message -> {
            notice(message);
            session.refreshCatalog();
        });

        setTop(header());
        footer.setPadding(new Insets(5, 14, 8, 14));
        footer.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);
        footer.visibleProperty().bind(footer.textProperty().isNotEmpty());
        footer.managedProperty().bind(footer.visibleProperty());
        setBottom(footer);

        session.problem.addListener((property, previous, current) -> notice(current));
        session.catalog.addListener((property, previous, current) -> configuration.refresh());
        session.connectedProperty().addListener((property, previous, current) -> {
            if (current) configuration.refresh();
        });
        session.observationsRevision.addListener((property, previous, current) -> refreshVisibleInspection());
        select(Destination.HOME);
        if (preferences.loadProblem() != null) notice(preferences.loadProblem());
    }

    private HBox header() {
        var brand = DashboardControls.heading("escorIA");
        var gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        var questionCount = new Button();
        questionCount.setId("pending-questions");
        questionCount.textProperty().bind(Bindings.createStringBinding(() ->
                "Questions (" + session.questions.get().size() + ")", session.questions));
        questionCount.setOnAction(event -> {
            select(Destination.HOME);
            home.showQuestions();
        });
        var core = new MenuButton();
        core.setId("core-menu");
        core.textProperty().bind(session.statusProperty());
        var reconnect = new MenuItem("Reconnect");
        reconnect.setOnAction(event -> session.connect(false));
        reconnect.disableProperty().bind(session.connectedProperty().or(session.connectingProperty()));
        var start = new MenuItem("Start core");
        start.setOnAction(event -> session.connect(true));
        start.disableProperty().bind(reconnect.disableProperty());
        var stop = new MenuItem("Stop core…");
        stop.setOnAction(event -> confirmStop(false));
        stop.disableProperty().bind(session.connectedProperty().not());
        var restart = new MenuItem("Restart core…");
        restart.setOnAction(event -> confirmStop(true));
        restart.disableProperty().bind(stop.disableProperty());
        core.getItems().addAll(reconnect, start, stop, restart);
        var retry = new Button("Retry");
        retry.setId("retry-core");
        retry.textProperty().bind(Bindings.when(session.statusProperty().isEqualTo("Core stopped"))
                .then("Start core").otherwise("Retry"));
        retry.visibleProperty().bind(reconnect.disableProperty().not());
        retry.managedProperty().bind(retry.visibleProperty());
        retry.setOnAction(event -> session.connect(true));
        var bar = new HBox(8, brand, tab("Home", Destination.HOME), tab("Activity", Destination.ACTIVITY),
                tab("Configuration", Destination.CONFIGURATION), tab("Playground", Destination.PLAYGROUND),
                gap, questionCount, core, retry);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(10, 14, 9, 14));
        bar.setStyle("-fx-border-width: 0 0 1 0; -fx-border-color: -fx-box-border;");
        return bar;
    }

    private ToggleButton tab(String title, Destination target) {
        var button = new ToggleButton(title);
        button.setId("show-" + target.name().toLowerCase(java.util.Locale.ROOT));
        button.setToggleGroup(navigation);
        button.setOnAction(event -> select(target));
        tabs.put(target, button);
        return button;
    }

    private void select(Destination selected) {
        navigation.selectToggle(tabs.get(selected));
        if (destination == selected) return;
        destination = selected;
        setCenter(switch (selected) {
            case HOME -> home;
            case ACTIVITY -> activity;
            case CONFIGURATION -> configuration;
            case PLAYGROUND -> playground;
        });
        refreshVisibleInspection();
    }

    private void openEveryday(CallableTarget target) {
        select(Destination.HOME);
        home.open(target, null, null);
    }

    private void configureTarget(CallableTarget target) {
        select(Destination.CONFIGURATION);
        if (target.isFamily()) configuration.showPreferences();
        else if (target.operationId().matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) configuration.showRoutines();
        else configuration.showOperationSettings(target.operationId());
    }

    private void bookmark(String path) {
        select(Destination.CONFIGURATION);
        configuration.showInformation(path);
    }

    private void pin(CallableTarget target) { home.addPin(target); }

    private void inspectActivity(String id) {
        if (id == null) return;
        activity.select(id);
        activitySelection.select(id);
        select(Destination.ACTIVITY);
    }

    private void inspectPlayground(String id) {
        if (id == null) return;
        playground.showInspector();
        playgroundSelection.select(id);
        select(Destination.PLAYGROUND);
    }

    private void addComparison(String id) {
        if (id == null) return;
        playground.addRun(id);
        notice("Added to Playground comparison.");
    }

    private void rerun(String id) {
        session.inspect(id, reply -> {
            String operationId = reply.path("execution").path("operationId").asText();
            var target = CallableTarget.operation(operationId);
            JsonNode supplied = directInputs.get(id);
            if (destination == Destination.PLAYGROUND) {
                playground.open(target, supplied);
            } else {
                select(Destination.HOME);
                home.open(target, null, supplied);
            }
            if (supplied == null) notice("Enter the direct input for this run.");
        }, this::notice);
    }

    private void refreshVisibleInspection() {
        if (destination == Destination.ACTIVITY) activitySelection.refresh();
        else if (destination == Destination.PLAYGROUND && playground.showingInspector()) playgroundSelection.refresh();
    }

    private void confirmStop(boolean restart) {
        if (!session.connectedProperty().get()) return;
        int working = 0;
        for (var execution : session.executions.get()) if (DashboardSession.isActive(execution)) working++;
        var confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.initOwner(getScene().getWindow());
        confirm.setTitle(restart ? "Restart core" : "Stop core");
        confirm.setHeaderText(restart ? "Restart the resident core?" : "Stop the resident core?");
        confirm.setContentText(working + " active executions and " + session.questions.get().size()
                + " pending questions will end without resuming. Saved files and inspection records will remain.");
        var proceed = new ButtonType(restart ? "Restart core" : "Stop core", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        confirm.getButtonTypes().setAll(proceed, ButtonType.CANCEL);
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) == proceed) session.stop(restart);
    }

    boolean canClose() {
        if (!configuration.hasUnsavedChanges()) return true;
        var confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.initOwner(getScene().getWindow());
        confirm.setTitle("Close dashboard");
        confirm.setHeaderText("Discard unsaved dashboard edits?");
        confirm.setContentText("Work in the resident core will continue.");
        var discard = new ButtonType("Discard and close", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        confirm.getButtonTypes().setAll(discard, ButtonType.CANCEL);
        return confirm.showAndWait().orElse(ButtonType.CANCEL) == discard;
    }

    private void notice(String message) { footer.setText(message == null ? "" : message); }

    private final class InspectionSelection {
        private final ExecutionInspector inspector;
        private String id;
        private JsonNode shown;
        private boolean loading;
        private boolean refreshRequested;
        private long generation;

        private InspectionSelection(ExecutionInspector inspector) { this.inspector = inspector; }

        void select(String selected) {
            if (!selected.equals(id)) {
                id = selected;
                shown = null;
                loading = false;
                refreshRequested = false;
                generation++;
            }
            refresh();
        }

        void refresh() {
            if (id == null || !session.connectedProperty().get()) return;
            if (loading) {
                refreshRequested = true;
                return;
            }
            loading = true;
            long expected = generation;
            session.inspect(id, response -> {
                if (expected != generation) return;
                if (!response.equals(shown)) {
                    shown = response;
                    inspector.show(response);
                }
                finish();
            }, error -> {
                if (expected != generation) return;
                notice(error);
                finish();
            });
        }

        private void finish() {
            loading = false;
            if (refreshRequested) {
                refreshRequested = false;
                refresh();
            }
        }
    }
}
