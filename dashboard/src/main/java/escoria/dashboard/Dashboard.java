package escoria.dashboard;

import escoria.protocol.CoreClient;
import javafx.application.Application;
import javafx.stage.Stage;

public class Dashboard extends Application {
    private CoreClient client;

    private HomeView home;
    private ActivityView activity;
    private ConfigurationView configuration;
    private PlaygroundView playground;

    @Override
    public void start(Stage stage);

    @Override
    public void stop();
}
