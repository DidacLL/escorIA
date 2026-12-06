package escoria.dashboard;

import escoria.protocol.CoreEndpoint;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.nio.file.Path;
import java.util.Map;

/** Entry point for the dashboard's packaged launcher and an attached developer run. */
public final class DashboardMain {
    private DashboardMain() {}

    public static void main(String[] args) {
        Application.launch(DashboardApplication.class, args);
    }

    public static final class DashboardApplication extends Application {
        private DashboardSession session;

        @Override
        public void start(Stage stage) {
            var arguments = getParameters().getNamed();
            Path data = arguments.containsKey("data-dir") ? Path.of(arguments.get("data-dir")).toAbsolutePath()
                    : CoreEndpoint.applicationData();
            session = new DashboardSession(data, coreLauncher(arguments));
            var dashboard = new DashboardView(session, new DashboardPreferences(data));
            stage.setTitle("escorIA");
            stage.setMinWidth(840);
            stage.setMinHeight(560);
            stage.setScene(new Scene(dashboard, 1190, 780));
            stage.setOnCloseRequest(event -> {
                if (!dashboard.canClose()) event.consume();
            });
            stage.show();
            session.connect(true);
        }

        @Override
        public void stop() {
            if (session != null) session.close();
        }

        private static Path coreLauncher(Map<String, String> arguments) {
            String configured = arguments.get("core-launcher");
            if (configured != null) return Path.of(configured).toAbsolutePath();
            String dashboard = System.getProperty("jpackage.app-path");
            if (dashboard == null) return null;
            var executable = Path.of(dashboard).toAbsolutePath();
            String extension = executable.getFileName().toString().toLowerCase(java.util.Locale.ROOT)
                    .endsWith(".exe") ? ".exe" : "";
            return executable.resolveSibling("escorIA-core" + extension);
        }
    }
}
