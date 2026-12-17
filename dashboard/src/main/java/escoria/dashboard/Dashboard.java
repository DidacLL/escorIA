package escoria.dashboard;

import escoria.protocol.CoreClient;
import javafx.application.Application;
import javafx.stage.Stage;

public class Dashboard extends Application {
    private CoreClient client;

    @Override
    public void start(Stage stage);

    @Override
    public void stop();
}
