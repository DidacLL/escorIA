package escoria.dashboard;

import escoria.protocol.CoreClient;
import javafx.application.Application;
import javafx.stage.Stage;

/**
 * Independent JavaFX frontend for direct Operation use, Activity inspection, Configuration /
 * Routine editing and Playground experimentation.
 *
 * <p>Connects to the resident Core over loopback TCP via {@link CoreClient} and can read local
 * log files, documentation and owner files directly via {@code ApplicationPaths}. Closing the
 * Dashboard never interrupts ongoing work in the Core.
 */
// TODO: Implement start/stop lifecycle, connect CoreClient before building views, and wire navigation between the four views.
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
