package escoria.dashboard;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import escoria.protocol.ApplicationPaths;

import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Region;

/**
 * Configuration destination: Routine editing,
 * settings and owner-editable retained information.
 */
public class ConfigurationView extends BorderPane {

    private final RoutineEditor routineEditor;
    private final Label status = new Label();

    public ConfigurationView() {
        routineEditor = new RoutineEditor();

        var configuration = new Button("Configuration files");
        configuration.setMinWidth(Region.USE_PREF_SIZE);
        configuration.setOnAction(event ->
            open(ApplicationPaths.CONFIGURATION));

        var information = new Button("Retained information");
        information.setMinWidth(Region.USE_PREF_SIZE);
        information.setOnAction(event ->
            open(ApplicationPaths.INFORMATION));

        var controls = new FlowPane(8, 6, configuration, information);
        controls.setPadding(new Insets(8));

        setTop(controls);
        setCenter(routineEditor);
        setBottom(status);
    }

    public void ensureLoaded() {
        routineEditor.ensureLoaded();
    }

    public boolean mayClose(Runnable closeAfterResolution) {
        return routineEditor.mayClose(closeAfterResolution);
    }

    private void open(Path directory) {
        try {
            Files.createDirectories(directory);
            Desktop.getDesktop().open(directory.toFile());
            status.setText("");
        } catch (IOException | IllegalArgumentException | UnsupportedOperationException failure) {
            status.setText(failure.toString());
        }
    }
}
