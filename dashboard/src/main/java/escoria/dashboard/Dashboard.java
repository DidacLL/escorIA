package escoria.dashboard;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;

public class Dashboard extends Application {

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {

        var keyBindings = new KeyBindings();
        var routineEditor = new RoutineEditor(keyBindings);
        var configuration = new ConfigurationView(keyBindings);
        var playground = new PlaygroundView();

        var routinesTab = new Tab(
            "Routines", routineEditor
        );

        var configurationTab = new Tab(
            "Configuration", configuration
        );

        var playgroundTab = new Tab(
            "Playground", playground
        );

        var navigation = new TabPane();

        var activity = new ActivityView(runId -> {
            navigation.getSelectionModel().select(playgroundTab);
            playground.compareRun(runId);
        }, run -> {
            navigation.getSelectionModel().select(playgroundTab);
            playground.reuseInput(run);
        });
        activity.setOnReuseValue(value -> {
            navigation.getSelectionModel().select(playgroundTab);
            playground.reuseValue(value);
        });
        var activityTab = new Tab("Activity", activity);

        var home = new HomeView(
            () -> navigation.getSelectionModel().select(activityTab),
            () -> navigation.getSelectionModel().select(configurationTab),
            () -> navigation.getSelectionModel().select(playgroundTab)
        );

        var homeTab = new Tab("Home", home);

        navigation.getTabs().addAll(
            homeTab,
            activityTab,
            routinesTab,
            configurationTab,
            playgroundTab
        );

        navigation.setTabClosingPolicy(
            TabPane.TabClosingPolicy.UNAVAILABLE
        );

        navigation.getSelectionModel()
            .selectedItemProperty()
            .addListener((observable, previous, selected) -> {
                home.setObserving(selected == homeTab);
                activity.setObserving(selected == activityTab);
                if (selected == routinesTab) {
                    routineEditor.ensureLoaded();
                }
                if (selected == configurationTab) configuration.refreshSelected();
                playground.setObserving(selected == playgroundTab);
            });

        var notifications = new NotificationsBar();

        stage.setOnCloseRequest(event -> {
            if (!routineEditor.mayClose(stage::hide)) {
                event.consume();
            }
        });

        stage.setOnHidden(event -> {
            home.setObserving(false);
            activity.setObserving(false);
            playground.setObserving(false);
            notifications.setObserving(false);
            CoreRequest.close();
        });

        var root = new BorderPane(navigation);
        root.setBottom(notifications);
        notifications.setAvailableHeight(root.heightProperty());

        stage.setTitle("escorIA");
        var scene = new Scene(root);
        var directUseCss = Dashboard.class.getResource("direct-use.css");
        if (directUseCss != null) {
            scene.getStylesheets().add(directUseCss.toExternalForm());
        }
        stage.setScene(scene);

        home.setObserving(true);
        notifications.setObserving(true);

        stage.show();
    }
}
