package escoria.dashboard;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.stage.Stage;

public class Dashboard extends Application {

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        var home = new HomeView();
        var homeTab = new Tab("Home", home);

        var activity = new ActivityView();
        var activityTab = new Tab("Activity", activity);
        var navigation = new TabPane(
            homeTab,
            activityTab,
            new Tab("Configuration", new ConfigurationView()),
            new Tab("Playground", new PlaygroundView())
        );

        navigation.setTabClosingPolicy(
            TabPane.TabClosingPolicy.UNAVAILABLE
        );

        stage.setTitle("escorIA");
        stage.setScene(new Scene(navigation));
        navigation.getSelectionModel().selectedItemProperty()
            .addListener((observable, previous, selected) -> {
                home.setObserving(selected == homeTab);
                activity.setObserving(selected == activityTab);
            });
        stage.setOnHidden(event -> {
            home.setObserving(false);
            activity.setObserving(false);
        });
        home.setObserving(true);
        stage.show();
    }
}
