package escoria.dashboard;

import escoria.protocol.CoreClient;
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
        var navigation = new TabPane(
            new Tab("Home", new HomeView()),
            new Tab("Activity", new ActivityView()),
            new Tab("Configuration",
                new ConfigurationView(createClient())),
            new Tab("Playground", new PlaygroundView())
        );

        navigation.setTabClosingPolicy(
            TabPane.TabClosingPolicy.UNAVAILABLE
        );

        stage.setTitle("escorIA");
        stage.setScene(new Scene(navigation));
        stage.show();
    }

    // Construct a client using the established local endpoint.
    // The Core's startup endpoint configuration remains unfinished.
    private CoreClient createClient();
}
