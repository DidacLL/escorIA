package escoria.dashboard;

import javafx.scene.layout.BorderPane;

/**
 * Configuration destination: Routine editing,
 * settings and owner-editable retained information.
 */
public class ConfigurationView extends BorderPane {

    private final RoutineEditor routineEditor;

    public ConfigurationView() {
        routineEditor = new RoutineEditor();
        setCenter(routineEditor);

        // TODO: Add tabs/panels for editable configuration
        // files (ApplicationPaths.CONFIGURATION)
        // and retained information (ApplicationPaths.INFORMATION).
    }
}
